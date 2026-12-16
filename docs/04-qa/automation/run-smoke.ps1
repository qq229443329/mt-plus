# =============================================================================
# run-smoke.ps1 — G4 冒烟脚本：登录 → /auth/me → /auth/routers → /auth/perms → 登出 → 401 校验
# 覆盖：认证闭环、统一响应体契约、分页契约、排序白名单、未登录拦截、健康检查
# 用法（凭据一律通过参数传入，脚本内不含任何密码）：
#   pwsh -NoProfile -File .\run-smoke.ps1 -PlatformUser admin -PlatformPassword '***'
# 可选：
#   -BaseUrl http://127.0.0.1:8090/api   -ReportDir .\reports
#   -CaptchaKey <uuid> -CaptchaCode <4位>   （后端开启验证码时必须传）
#   -Perf                                    （追加性能冒烟：登录 P95）
# 退出码：0 = 全部通过；1 = 有失败；2 = 环境/前置不满足
# =============================================================================
#requires -Version 5.1
[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://127.0.0.1:8090/api',
    [string]$PlatformTenantCode = 'platform',
    [Parameter(Mandatory)][string]$PlatformUser,
    [Parameter(Mandatory)][string]$PlatformPassword,
    [string]$CaptchaKey,
    [string]$CaptchaCode,
    [switch]$Perf,
    [string]$ReportDir
)

# common.ps1 为 UTF-8 无 BOM（项目规则，见 P-17）；Windows PowerShell 5.1 会按 ANSI/GBK
# 读取导致中文乱码与解析失败，因此显式按 UTF-8 解码后 dot-source（PS 5.1 / 7 均可用）。
. ([scriptblock]::Create([System.Text.Encoding]::UTF8.GetString([System.IO.File]::ReadAllBytes((Join-Path $PSScriptRoot 'common.ps1')))))

Initialize-TestRun -BaseUrl $BaseUrl -RunName 'run-smoke' -ReportDir $ReportDir

# ---------- 0. 环境前置 ------------------------------------------------------
Write-Host "--- 前置检查 ---" -ForegroundColor Cyan

$healthOk = $false
Test-Case -Id 'SM-00' -Title '健康检查 GET /actuator/health 返回 UP' -Action {
    $r = Invoke-Api -Method GET -Path ((Get-ApiOrigin) + '/actuator/health')
    $status = [string](Get-Prop $r.Json 'status')
    $script:healthOk = ($r.Status -eq 200 -and $status -eq 'UP')
    Assert-True -Condition $script:healthOk -Expected 'HTTP 200 且 status=UP' -Actual "HTTP $($r.Status) status=$status" -Detail 'AC-31-1；若失败先确认应用已启动在 8090'
}
if (-not $script:healthOk) {
    Write-Host "健康检查未通过，后续用例大概率全部失败。请先启动后端：" -ForegroundColor Red
    Write-Host "  cd mt-server; `$env:MT_PROFILE=mysql; java -Dfile.encoding=UTF-8 -jar mt-admin\target\mt-admin-1.0.0.jar --mt.auth.captcha-enabled=false" -ForegroundColor Yellow
    Write-TestSummary -RunName 'run-smoke' | Out-Null
    exit 2
}

# ---------- 1. 验证码契约 ----------------------------------------------------
$cap = $null
Test-Case -Id 'SM-01' -Title 'GET /auth/captcha 契约（enabled 布尔 / captchaKey UUID / expireSeconds=120 / data URL）' -Action {
    $script:cap = Get-CaptchaState
    $r = $script:cap.Response
    $exp = Get-Prop $r.Data 'expireSeconds'
    $img = [string](Get-Prop $r.Data 'captchaImage')
    $ok = ($r.Status -eq 200 -and [string]$r.Code -eq '00000' -and (Get-Prop $r.Data 'enabled') -is [bool])
    $detail = ''
    if ($script:cap.Enabled -eq $true) {
        $ok = $ok -and ($script:cap.Key -match '^[0-9a-fA-F-]{36}$') -and ($exp -eq 120) -and $img.StartsWith('data:image/png;base64,')
        $detail = 'AC-06 契约：captchaImage 为 base64 data URL（v1.3）'
    } else {
        $detail = 'captcha.enabled=false（脚本化冒烟推荐配置），此时 captchaKey/Image 为 null'
    }
    Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + enabled 为布尔 + （启用时）key/120s/data URL' -Actual ("HTTP {0} code={1} enabled={2} expire={3}" -f $r.Status, $r.Code, $script:cap.Enabled, $exp) -Detail $detail
}

if ($script:cap.Enabled -eq $true -and -not $CaptchaCode) {
    Write-Host ""
    Write-Host "后端已启用图形验证码，但脚本未拿到验证码。" -ForegroundColor Yellow
    Write-Host "两种处理方式（任选其一）：" -ForegroundColor Yellow
    Write-Host "  1) 用 --mt.auth.captcha-enabled=false 重启后端（dev-log §5 推荐）" -ForegroundColor Yellow
    Write-Host "  2) 手工从 /auth/captcha 的图片识别 4 位码后传入 -CaptchaKey <uuid> -CaptchaCode <code>" -ForegroundColor Yellow
    Write-TestSummary -RunName 'run-smoke' | Out-Null
    exit 2
}

# ---------- 2. 登录 ----------------------------------------------------------
$platform = $null
Test-Case -Id 'SM-02' -Title '平台管理员登录成功（sessionId 非空、响应无 password）' -Action {
    $script:platform = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $PlatformUser -Password $PlatformPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    $r = $script:platform.Response
    $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and ($script:platform.SessionId.Length -ge 32)
    $noPwd = -not ($r.Raw -match '"password"')
    Assert-True -Condition ($ok -and $noPwd) -Expected 'HTTP 200 + code=00000 + sessionId 非空 + 响应不含 password' -Actual ("HTTP {0} code={1} sessionId长度={2} 含password={3}" -f $r.Status, $r.Code, $script:platform.SessionId.Length, (-not $noPwd)) -Detail 'AC-05-1 / N-04'
}

Test-Case -Id 'SM-03' -Title '登录响应体字段集合恰为 {code,msg,data,traceId}（P-04 回归）' -Action {
    Assert-FieldSet -Response $script:platform.Response -Note 'P-04：不得出现 success 字段'
}

Test-Case -Id 'SM-04' -Title '登录响应 data 含契约字段且不含 password' -Action {
    $d = $script:platform.Data
    $need = @('sessionId', 'userId', 'username', 'tenantId', 'tenantCode', 'tenantName', 'currentTenantId', 'isPlatformAdmin', 'expireSeconds')
    $missing = @($need | Where-Object { -not (Test-HasProp $d $_) })
    $ok = ($missing.Count -eq 0) -and (-not (Test-HasProp $d 'password'))
    Assert-True -Condition $ok -Expected ('data 含 ' + ($need -join ',') + '；不含 password') -Actual ('缺失=' + ($missing -join ',') + '；含password=' + (Test-HasProp $d 'password')) -Detail 'api-contract §A2'
}

if ($null -eq $script:platform) {
    Write-Host "登录失败，无法继续。请检查 -PlatformUser/-PlatformPassword 与租户编码。" -ForegroundColor Red
    Write-TestSummary -RunName 'run-smoke' | Out-Null
    exit 2
}

# ---------- 3. /auth/me -----------------------------------------------------
Test-Case -Id 'SM-05' -Title 'GET /auth/me 返回当前用户与租户（字段名 isPlatformAdmin，P-05 回归）' -Action {
    $r = Invoke-Api -Method GET -Path '/auth/me' -Headers $script:platform.AuthHeader
    $d = $r.Data
    $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000')
    $ok = $ok -and (Test-HasProp $d 'isPlatformAdmin') -and (-not (Test-HasProp $d 'platformAdmin'))
    $ok = $ok -and (Test-HasProp $d 'roleNames') -and (Test-HasProp $d 'dataScope') -and (Test-HasProp $d 'currentTenantId')
    Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + 含 isPlatformAdmin/roleNames/dataScope/currentTenantId，无 platformAdmin' -Actual ("HTTP {0} code={1} 字段={2}" -f $r.Status, $r.Code, (@($d.PSObject.Properties.Name) -join ',')) -Detail 'AC-07-1 滑动续期；dev-log P-05'
}

# ---------- 4. /auth/routers ------------------------------------------------
Test-Case -Id 'SM-06' -Title 'GET /auth/routers 返回 M/C 路由树且不含 F 按钮节点' -Action {
    $r = Invoke-Api -Method GET -Path '/auth/routers' -Headers $script:platform.AuthHeader
    $nodes = @($r.Data)
    $count = Count-TreeNodes -Nodes $nodes
    $hasF = Test-TreeHasButtonNode -Nodes $nodes
    $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and ($count -ge 14) -and (-not $hasF)
    Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + 节点数≥14 + 无 menuType=F' -Actual ("HTTP {0} code={1} 节点数={2} 含F={3}" -f $r.Status, $r.Code, $count, $hasF) -Detail 'AC-23-1（M/C 共 14 条）'
}

# ---------- 5. /auth/perms --------------------------------------------------
Test-Case -Id 'SM-07' -Title 'GET /auth/perms 超管返回全部 60 个权限码' -Action {
    $r = Invoke-Api -Method GET -Path '/auth/perms' -Headers $script:platform.AuthHeader
    $codes = @($r.Data)
    $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and ($codes.Count -eq 60)
    Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + 数组长度=60' -Actual ("HTTP {0} code={1} 长度={2}" -f $r.Status, $r.Code, $codes.Count) -Detail 'AC-23-4（permission-model §3.3+§3.4 共 60 个）'
}

# ---------- 6. 租户列表与分页契约 -------------------------------------------
$tenantProbe = Invoke-Api -Method GET -Path '/system/tenant/page?pageNum=1&pageSize=10' -Headers $script:platform.AuthHeader
$tenantTotal = Get-Prop $tenantProbe.Data 'total'
if ($tenantProbe.Status -eq 200 -and $tenantTotal -lt 2) {
    Skip-Case -Id 'SM-08' -Title 'GET /system/tenant/page 含平台租户且置顶' `
        -Reason ("前置数据缺失：当前库仅 {0} 个租户（AC-01-1 要求 total≥2）。H2 seed 只有平台租户 → E1 不适用，由 E2 覆盖" -f $tenantTotal)
} else {
    Test-Case -Id 'SM-08' -Title 'GET /system/tenant/page 含平台租户且置顶' -Action {
        $items = Get-PageItems -Response $tenantProbe
        $first = if ($items.Count -gt 0) { Get-Prop $items[0] 'tenantId' } else { $null }
        $ok = ($tenantProbe.Status -eq 200) -and ([string]$tenantProbe.Code -eq '00000') -and ($tenantTotal -ge 2) -and ([string]$first -eq '0')
        Assert-True -Condition $ok -Expected 'HTTP 200 + total≥2 + list[0].tenantId=0' -Actual ("HTTP {0} code={1} total={2} first={3}" -f $tenantProbe.Status, $tenantProbe.Code, $tenantTotal, $first) -Detail 'AC-01-1'
    }
}

Test-Case -Id 'SM-09' -Title '分页越界 pageSize=101 返回 400 A0210' -Action {
    $r = Invoke-Api -Method GET -Path '/system/tenant/page?pageNum=1&pageSize=101' -Headers $script:platform.AuthHeader
    Assert-Api -Response $r -Status 400 -Code 'A0210' -Note 'AC-01-4 / G-01'
}

Test-Case -Id 'SM-10' -Title '分页响应 data 含 total/pageNum/pageSize/list' -Action {
    $r = Invoke-Api -Method GET -Path '/system/tenant/page?pageNum=1&pageSize=5' -Headers $script:platform.AuthHeader
    $d = $r.Data
    $need = @('total', 'pageNum', 'pageSize', 'list')
    $missing = @($need | Where-Object { -not (Test-HasProp $d $_) })
    $ok = ($missing.Count -eq 0) -and ([string](Get-Prop $d 'pageSize') -eq '5')
    Assert-True -Condition $ok -Expected 'data 含 total/pageNum/pageSize/list 且 pageSize 回显 5' -Actual ('缺失=' + ($missing -join ',')) -Detail 'AC-F57-2'
}

Test-Case -Id 'SM-11' -Title '排序注入串 orderBy 被忽略（不报错、不改变结果集）' -Action {
    $base = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=10' -Headers $script:platform.AuthHeader
    $inject = Invoke-Api -Method GET -Path ('/system/user/page?pageNum=1&pageSize=10&orderBy=' + [uri]::EscapeDataString('createTime;DROP TABLE sys_user')) -Headers $script:platform.AuthHeader
    $t1 = Get-Prop $base.Data 'total'
    $t2 = Get-Prop $inject.Data 'total'
    $ok = ($inject.Status -eq 200) -and ([string]$inject.Code -eq '00000') -and ([string]$t1 -eq [string]$t2)
    Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + total 与不带 orderBy 时一致' -Actual ("HTTP {0} code={1} total(正常)={2} total(注入)={3}" -f $inject.Status, $inject.Code, $t1, $t2) -Detail 'G-02 / api-contract §1.3：非白名单忽略不报错；P-12 同类风险'
}

# ---------- 7. 未登录与伪造头 -----------------------------------------------
Test-Case -Id 'SM-12' -Title '未登录访问业务接口返回 401 A0230' -Action {
    $r = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=10'
    Assert-Api -Response $r -Status 401 -Code 'A0230' -Note 'AC-07-3' -Extra {
        param($resp)
        if ($null -ne $resp.Data) { return '未登录响应 data 必须为 null' }
        return $true
    }
}

Test-Case -Id 'SM-13' -Title '仅带 X-Tenant-Id（无会话、无签名）返回 401 A0230' -Action {
    $r = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=10' -Headers @{ 'X-Tenant-Id' = '2' }
    Assert-Api -Response $r -Status 401 -Code 'A0230' -Note 'AC-27-5（防伪造租户头，R-05）'
}

Test-Case -Id 'SM-14' -Title '伪造 X-Internal-Sign 返回 401 A0230' -Action {
    $ts = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $h = @{ 'X-Tenant-Id' = '2'; 'X-Internal-Sign' = 'deadbeef'; 'X-Timestamp' = [string]$ts }
    $r = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=10' -Headers $h
    Assert-Api -Response $r -Status 401 -Code 'A0230' -Note 'HS-08 内部调用伪造'
}

# ---------- 8. 登出与失效 ---------------------------------------------------
Test-Case -Id 'SM-15' -Title '登出后旧会话访问返回 401 A0230' -Action {
    $tmp = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $PlatformUser -Password $PlatformPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    $out = Invoke-Api -Method POST -Path '/auth/logout' -Headers $tmp.AuthHeader
    $after = Invoke-Api -Method GET -Path '/auth/me' -Headers $tmp.AuthHeader
    $ok = ($out.Status -eq 200) -and ([string]$out.Code -eq '00000') -and ($after.Status -eq 401) -and ([string]$after.Code -eq 'A0230')
    Assert-True -Condition $ok -Expected '登出 200 + 旧会话 401 A0230' -Actual ("登出 HTTP {0} {1}；旧会话 HTTP {2} {3}" -f $out.Status, $out.Code, $after.Status, $after.Code) -Detail 'AC-10-1'
}

Test-Case -Id 'SM-16' -Title '重复登出幂等返回 200 00000' -Action {
    $r = Invoke-Api -Method POST -Path '/auth/logout'
    Assert-Api -Response $r -Status 200 -Code '00000' -Note 'AC-10-2（无会话调用登出也必须成功）'
}

Test-Case -Id 'SM-17' -Title 'traceId 与响应头 X-Trace-Id 一致（N-09）' -Action {
    $r = Invoke-Api -Method GET -Path '/auth/me' -Headers $script:platform.AuthHeader
    $hdr = $r.HeaderTrace
    if ($hdr -is [array]) { $hdr = $hdr[0] }
    $ok = ($r.TraceId) -and ($hdr) -and ([string]$r.TraceId -eq [string]$hdr)
    Assert-True -Condition $ok -Expected '响应体 traceId = 响应头 X-Trace-Id' -Actual ("body={0} header={1}" -f $r.TraceId, $hdr) -Detail 'N-09'
}

# ---------- 8. 契约端点存在性探针（67 个，防"漏交付"） ----------------------
Test-Case -Id 'SM-18' -Title '契约 67 端点存在性探针（未知路径=404 A0203 → 一个都不许命中）' -Action {
    $H = $script:platform.AuthHeader
    # 1) 采集真实 ID（详情类端点必须用"存在"的 ID，否则合法 A0203 会与"端点缺失"混淆）
    $ids = @{}
    $u = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $u).Count -gt 0) { $ids['userId'] = @(Get-PageItems -Response $u)[0].userId }
    $ro = Invoke-Api -Method GET -Path '/system/role/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $ro).Count -gt 0) { $ids['roleId'] = @(Get-PageItems -Response $ro)[0].roleId }
    $mn = Invoke-Api -Method GET -Path '/system/menu/tree' -Headers $H
    if (@($mn.Data).Count -gt 0) { $ids['menuId'] = @($mn.Data)[0].menuId }
    $dp = Invoke-Api -Method GET -Path '/system/dept/tree' -Headers $H
    if (@($dp.Data).Count -gt 0) { $ids['deptId'] = @($dp.Data)[0].deptId }
    $tn = Invoke-Api -Method GET -Path '/system/tenant/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $tn).Count -gt 0) { $ids['tenantId'] = @(Get-PageItems -Response $tn)[0].tenantId }
    $dt = Invoke-Api -Method GET -Path '/system/dict/type/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $dt).Count -gt 0) { $ids['dictTypeId'] = @(Get-PageItems -Response $dt)[0].dictTypeId }
    $dd = Invoke-Api -Method GET -Path '/system/dict/data/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $dd).Count -gt 0) { $ids['dictDataId'] = @(Get-PageItems -Response $dd)[0].dictDataId }
    $pr = Invoke-Api -Method GET -Path '/demo/product/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $pr).Count -gt 0) { $ids['productId'] = @(Get-PageItems -Response $pr)[0].productId }
    $ss = Invoke-Api -Method GET -Path '/monitor/session/page?pageNum=1&pageSize=1' -Headers $H
    if (@(Get-PageItems -Response $ss).Count -gt 0) { $ids['sessionKey'] = @(Get-PageItems -Response $ss)[0].sessionKey }

    # 2) 契约 67 端点（与 api-contract.md 对齐；写操作只做"空体/不存在 ID"探测，不破坏数据）
    $eps = @(
        @{ m = 'GET'; p = '/auth/captcha'; q = $false }, @{ m = 'POST'; p = '/auth/login'; q = $false },
        @{ m = 'GET'; p = '/auth/me'; q = $false },
        @{ m = 'GET'; p = '/auth/routers'; q = $false }, @{ m = 'GET'; p = '/auth/perms'; q = $false },
        @{ m = 'POST'; p = '/auth/tenant/switch'; q = $false }, @{ m = 'POST'; p = '/auth/tenant/switch/exit'; q = $false },
        @{ m = 'GET'; p = '/profile'; q = $false }, @{ m = 'PUT'; p = '/profile'; q = $false }, @{ m = 'PUT'; p = '/profile/password'; q = $false },
        @{ m = 'GET'; p = '/system/tenant/page'; q = $false }, @{ m = 'GET'; p = '/system/tenant/options'; q = $false },
        @{ m = 'GET'; p = '/system/tenant/{tenantId}'; q = $false }, @{ m = 'POST'; p = '/system/tenant'; q = $false },
        @{ m = 'PUT'; p = '/system/tenant'; q = $false }, @{ m = 'PUT'; p = '/system/tenant/status'; q = $false },
        @{ m = 'DELETE'; p = '/system/tenant/{tenantId}'; q = $true }, @{ m = 'GET'; p = '/system/tenant/{tenantId}/config'; q = $false },
        @{ m = 'PUT'; p = '/system/tenant/{tenantId}/config'; q = $false },
        @{ m = 'GET'; p = '/system/dept/tree'; q = $false }, @{ m = 'GET'; p = '/system/dept/{deptId}'; q = $false },
        @{ m = 'POST'; p = '/system/dept'; q = $false }, @{ m = 'PUT'; p = '/system/dept'; q = $false },
        @{ m = 'DELETE'; p = '/system/dept/{deptId}'; q = $true },
        @{ m = 'GET'; p = '/system/user/page'; q = $false }, @{ m = 'GET'; p = '/system/user/{userId}'; q = $false },
        @{ m = 'POST'; p = '/system/user'; q = $false }, @{ m = 'PUT'; p = '/system/user'; q = $false },
        @{ m = 'PUT'; p = '/system/user/status'; q = $false }, @{ m = 'PUT'; p = '/system/user/{userId}/password'; q = $true },
        @{ m = 'PUT'; p = '/system/user/{userId}/roles'; q = $true }, @{ m = 'DELETE'; p = '/system/user/{userId}'; q = $true },
        @{ m = 'GET'; p = '/system/role/page'; q = $false }, @{ m = 'GET'; p = '/system/role/options'; q = $false },
        @{ m = 'GET'; p = '/system/role/{roleId}'; q = $false }, @{ m = 'POST'; p = '/system/role'; q = $false },
        @{ m = 'PUT'; p = '/system/role'; q = $false }, @{ m = 'PUT'; p = '/system/role/status'; q = $false },
        @{ m = 'DELETE'; p = '/system/role/{roleId}'; q = $true }, @{ m = 'GET'; p = '/system/role/{roleId}/menus'; q = $false },
        @{ m = 'PUT'; p = '/system/role/{roleId}/menus'; q = $false }, @{ m = 'GET'; p = '/system/role/{roleId}/data-scope'; q = $false },
        @{ m = 'PUT'; p = '/system/role/{roleId}/data-scope'; q = $false },
        @{ m = 'GET'; p = '/system/menu/tree'; q = $false }, @{ m = 'GET'; p = '/system/menu/{menuId}'; q = $false },
        @{ m = 'POST'; p = '/system/menu'; q = $false }, @{ m = 'PUT'; p = '/system/menu'; q = $false },
        @{ m = 'DELETE'; p = '/system/menu/{menuId}'; q = $true },
        @{ m = 'GET'; p = '/monitor/session/page'; q = $false }, @{ m = 'DELETE'; p = '/monitor/session/{sessionKey}'; q = $true },
        @{ m = 'GET'; p = '/monitor/login-log/page'; q = $false }, @{ m = 'GET'; p = '/monitor/oper-log/page'; q = $false },
        @{ m = 'GET'; p = '/system/dict/type/page'; q = $false }, @{ m = 'POST'; p = '/system/dict/type'; q = $false },
        @{ m = 'PUT'; p = '/system/dict/type'; q = $false }, @{ m = 'DELETE'; p = '/system/dict/type/{dictTypeId}'; q = $true },
        @{ m = 'GET'; p = '/system/dict/data/list'; q = $false }, @{ m = 'POST'; p = '/system/dict/data'; q = $false },
        @{ m = 'PUT'; p = '/system/dict/data'; q = $false }, @{ m = 'DELETE'; p = '/system/dict/data/{dictDataId}'; q = $true },
        @{ m = 'GET'; p = '/system/dict/data/page'; q = $false },
        @{ m = 'GET'; p = '/demo/product/page'; q = $false }, @{ m = 'GET'; p = '/demo/product/{productId}'; q = $false },
        @{ m = 'POST'; p = '/demo/product'; q = $false }, @{ m = 'PUT'; p = '/demo/product'; q = $false },
        @{ m = 'DELETE'; p = '/demo/product/{productId}'; q = $true },
        # 登出放最后：它会注销当前会话，必须最后探（探完立即重新登录，避免影响后续用例）
        @{ m = 'POST'; p = '/auth/logout'; q = $false }
    )

    # 3) 逐个探测：详情/写操作优先用真实 ID；缺失 ID 时退化为 999999 并仅记录响应码
    $missing = @()
    $called = 0
    $noId = 0
    foreach ($e in $eps) {
        $path = $e.p
        $usesId = $path -match '\{(\w+)\}'
        if ($usesId) {
            $key = $Matches[1]
            # 安全红线：只有 GET（只读）才用真实 ID；POST/PUT/DELETE 一律用 999999，绝不触碰真实数据
            if ($e.m -eq 'GET' -and $ids.ContainsKey($key) -and $ids[$key]) {
                $path = $path -replace '\{\w+\}', [string]$ids[$key]
            } else {
                $path = $path -replace '\{\w+\}', '999999'
                $noId++
            }
        }
        $body = $null
        if ($e.m -eq 'POST' -or $e.m -eq 'PUT') { $body = @{} }
        $r = Invoke-Api -Method $e.m -Path $path -Headers $H -Body $body
        $called++
        # 端点不存在 → 404 A0203（P-35 语义）；数据不存在也会 404 A0203，
        # 因此对"用了真实 ID"的端点要求非 404；对"无 ID 退化 999999"的仅记录
        $usedRealId = -not ($path -match '999999')
        if ($r.Status -eq 404 -and [string]$r.Code -eq 'A0203' -and $usedRealId) {
            $missing += ("{0} {1} → 404 A0203" -f $e.m, $path)
        }
    }
    $ok = ($missing.Count -eq 0)
    # 探针最后一项是 POST /auth/logout（会注销当前会话）→ 立即重新登录，保证后续用例可用
    try {
        $script:platform = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $PlatformUser -Password $PlatformPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    } catch {
        $missing += "探针后重新登录失败：" + $_.Exception.Message
        $ok = $false
    }
    Assert-True -Condition $ok -Expected '67/67 端点存在（用真实 ID 的端点不得返回 404 A0203）' -Actual ("探测 $called 个；判定缺失 $($missing.Count) 个；无 ID 退化 $noId 个" + $(if ($missing.Count) { "：" + ($missing -join ' | ') } else { '' })) -Detail '漏交付检测（BUG-007 类问题）；未知路径现在返回 404 A0203（P-35）'
}

# ---------- 9. 个人中心（P1/P2/P3，BUG-007 回归） ---------------------------
Test-Case -Id 'SM-19' -Title 'P1 GET /profile 返回本人资料（不含 password）' -Action {
    $r = Invoke-Api -Method GET -Path '/profile' -Headers $script:platform.AuthHeader
    $d = $r.Data
    $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and (Test-HasProp $d 'username') -and (Test-HasProp $d 'roleNames') -and (-not (Test-HasProp $d 'password'))
    Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + 含 username/roleNames + 不含 password' -Actual ("HTTP {0} code={1} 字段={2}" -f $r.Status, $r.Code, (@($d.PSObject.Properties.Name) -join ',')) -Detail 'AC-F17-1 / BUG-007 回归'
}

Test-Case -Id 'SM-20' -Title 'P2 更新语义：只传 nickname → phone/email/avatar 必须保持原值' -Action {
    $before = Invoke-Api -Method GET -Path '/profile' -Headers $script:platform.AuthHeader
    $b = $before.Data
    $nick = 'QA昵称' + (Get-Random -Maximum 9999)
    $r = Invoke-Api -Method PUT -Path '/profile' -Headers $script:platform.AuthHeader -Body @{ nickname = $nick }
    $after = Invoke-Api -Method GET -Path '/profile' -Headers $script:platform.AuthHeader
    $a = $after.Data
    $same = ([string](Get-Prop $b 'phone') -eq [string](Get-Prop $a 'phone')) -and
            ([string](Get-Prop $b 'email') -eq [string](Get-Prop $a 'email')) -and
            ([string](Get-Prop $b 'avatar') -eq [string](Get-Prop $a 'avatar'))
    $ok = ($r.Status -eq 200) -and ([string](Get-Prop $a 'nickname') -eq $nick) -and $same
    Assert-True -Condition $ok -Expected 'HTTP 200 + nickname 已更新 + phone/email/avatar 保持原值' -Actual ("HTTP {0} nickname={1} 其它字段未变={2}" -f $r.Status, (Get-Prop $a 'nickname'), $same) -Detail 'P2 更新语义（Lead 裁决）：null/缺失=保持原值；空串=清空（phone/email/avatar）'
}

Test-Case -Id 'SM-21' -Title 'P2 异常：nickname 空串 → A0200；不可自改字段 → A0205' -Action {
    $r1 = Invoke-Api -Method PUT -Path '/profile' -Headers $script:platform.AuthHeader -Body @{ nickname = '' }
    $r2 = Invoke-Api -Method PUT -Path '/profile' -Headers $script:platform.AuthHeader -Body @{ nickname = 'QA'; username = 'hacker' }
    $ok = ($r1.Status -eq 400 -and [string]$r1.Code -eq 'A0200') -and ($r2.Status -eq 400 -and [string]$r2.Code -eq 'A0205')
    Assert-True -Condition $ok -Expected 'nickname 空串 → 400 A0200；带 username → 400 A0205' -Actual ("空串 HTTP {0} {1}；带 username HTTP {2} {3}" -f $r1.Status, $r1.Code, $r2.Status, $r2.Code) -Detail 'AC-F17-2'
}

Test-Case -Id 'SM-22' -Title 'P3 改密错误码顺序：A0400 → A0200 → A0401 → A0402' -Action {
    $H = $script:platform.AuthHeader
    $r400 = Invoke-Api -Method PUT -Path '/profile/password' -Headers $H -Body @{ oldPassword = 'admin123'; newPassword = '12345678'; confirmPassword = '12345678' }
    $r200 = Invoke-Api -Method PUT -Path '/profile/password' -Headers $H -Body @{ oldPassword = 'admin123'; newPassword = 'NewPass11'; confirmPassword = 'NewPass22' }
    $r401 = Invoke-Api -Method PUT -Path '/profile/password' -Headers $H -Body @{ oldPassword = 'WrongOld1'; newPassword = 'NewPass11'; confirmPassword = 'NewPass11' }
    $r402 = Invoke-Api -Method PUT -Path '/profile/password' -Headers $H -Body @{ oldPassword = 'admin123'; newPassword = 'admin123'; confirmPassword = 'admin123' }
    $ok = ($r400.Status -eq 400 -and [string]$r400.Code -eq 'A0400') -and
          ($r200.Status -eq 400 -and [string]$r200.Code -eq 'A0200') -and
          ($r401.Status -eq 400 -and [string]$r401.Code -eq 'A0401') -and
          ($r402.Status -eq 400 -and [string]$r402.Code -eq 'A0402')
    Assert-True -Condition $ok -Expected 'A0400 / A0200 / A0401 / A0402 依次命中' -Actual ("{0} | {1} | {2} | {3}" -f $r400.Code, $r200.Code, $r401.Code, $r402.Code) -Detail 'AC-F16-2/3/4；密码未变'
}

Test-Case -Id 'SM-23' -Title 'P3 改密成功：只删其它会话，当前会话保留（双会话断言）' -Action {
    # 用一次性临时账号避免改动 seed 账号口令
    $sfx = -join (1..6 | ForEach-Object { '0123456789abcdef'[(Get-Random -Maximum 16)] })
    $uname = "qa_pw_$sfx"
    $H = $script:platform.AuthHeader
    $cu = Invoke-Api -Method POST -Path '/system/user' -Headers $H -Body @{ username = $uname; nickname = 'QA改密'; password = 'Test1234'; status = '0' }
    if ($cu.Status -ne 200) { return Assert-True -Condition $false -Expected '创建临时用户 200' -Actual ("HTTP {0} {1}" -f $cu.Status, $cu.Code) -Detail '前置失败' }
    $uid = $cu.Data.userId
    $s1 = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $uname -Password 'Test1234'
    $s2 = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $uname -Password 'Test1234'
    $chg = Invoke-Api -Method PUT -Path '/profile/password' -Headers $s1.AuthHeader -Body @{ oldPassword = 'Test1234'; newPassword = 'NewPass99'; confirmPassword = 'NewPass99' }
    $cur = Invoke-Api -Method GET -Path '/auth/me' -Headers $s1.AuthHeader
    $other = Invoke-Api -Method GET -Path '/auth/me' -Headers $s2.AuthHeader
    $ok = ($chg.Status -eq 200) -and ($cur.Status -eq 200) -and ($other.Status -eq 401) -and ([string]$other.Code -eq 'A0230')
    # 清理：删除临时用户（先停用）
    Invoke-Api -Method PUT -Path '/system/user/status' -Headers $H -Body @{ userId = [int]$uid; status = '1' } | Out-Null
    Invoke-Api -Method DELETE -Path ("/system/user/" + $uid) -Headers $H | Out-Null
    Assert-True -Condition $ok -Expected '改密 200 + 当前会话仍 200 + 其它会话 401 A0230' -Actual ("改密 {0}；当前 {1}；其它 {2} {3}" -f $chg.Status, $cur.Status, $other.Status, $other.Code) -Detail 'AC-F16-1（只删其它会话）'
}

# ---------- 10. 性能冒烟（可选） ---------------------------------------------
if ($Perf) {
    Test-Case -Id 'SM-P1' -Title '性能冒烟：登录 P95 ≤ 500ms（串行 20 次）' -Action {
        $times = @()
        for ($i = 0; $i -lt 20; $i++) {
            $body = @{ tenantCode = $PlatformTenantCode; username = $PlatformUser; password = $PlatformPassword }
            if ($CaptchaKey) { $body['captchaKey'] = $CaptchaKey; $body['captchaCode'] = $CaptchaCode }
            $r = Invoke-Api -Method POST -Path '/auth/login' -Body $body
            if ($r.Status -eq 200) {
                $times += $r.ElapsedMs
                Invoke-Api -Method POST -Path '/auth/logout' -Headers @{ Authorization = "Session $(Get-Prop $r.Data 'sessionId')" } | Out-Null
            }
        }
        $sorted = @($times | Sort-Object)
        $p95 = if ($sorted.Count -gt 0) { $sorted[[math]::Floor($sorted.Count * 0.95) - 1] } else { -1 }
        $avg = if ($sorted.Count -gt 0) { [int](($sorted | Measure-Object -Average).Average) } else { -1 }
        Assert-True -Condition ($sorted.Count -ge 18 -and $p95 -le 500) -Expected '成功≥18 次且 P95 ≤ 500ms' -Actual ("成功={0} P95={1}ms 平均={2}ms" -f $sorted.Count, $p95, $avg) -Detail 'N-01（本机、无外网；仅冒烟非压测）'
    }
}

# ---------- 收尾 -------------------------------------------------------------
Disconnect-Mtrbac -Session $script:platform
$exitCode = Write-TestSummary -RunName 'run-smoke'
exit $exitCode
