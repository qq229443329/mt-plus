# =============================================================================
# run-security.ps1 — G4 越权矩阵核心场景自动化（对应 docs/04-qa/security-matrix.md）
# 覆盖：跨租户 A0302 / 数据范围外 A0304 / 无权限码 A0301 / 未登录 A0230
#        + 高危场景 HS-01~HS-09 的核心 9 条
# 输出：通过/失败/跳过计数 + 失败明细 + CSV/JSON 报告；退出码非 0 表示有失败
# 用法（凭据一律参数传入）：
#   pwsh -NoProfile -File .\run-security.ps1 `
#        -PlatformUser admin -PlatformPassword '***' `
#        -TenantAUser a_admin -TenantAPassword '***'
# 可选（缺省则相关用例 SKIP）：
#   -TenantBUser b_admin -TenantBPassword '***'
#   -DevUser a_scope5 -DevPassword '***'        （数据范围攻击者 scope=5；seed-test-data v1.1 账号名）
#   -MinUser a_min -MinPassword '***'            （无权限码攻击者，仅有 profile:query）
#   -IncludeTenantSuspend                         （追加"租户停用后旧会话 A0303"，会临时停用租户 B）
# 退出码：0 = 全部通过；1 = 有失败；2 = 前置不满足（无法登录平台管理员）
# =============================================================================
#requires -Version 5.1
[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://127.0.0.1:8090/api',
    [Parameter(Mandatory)][string]$PlatformUser,
    [Parameter(Mandatory)][string]$PlatformPassword,
    [string]$PlatformTenantCode = 'platform',
    [Parameter(Mandatory)][string]$TenantAUser,
    [Parameter(Mandatory)][string]$TenantAPassword,
    [string]$TenantACode = 'tenantA',
    [string]$TenantBUser,
    [string]$TenantBPassword,
    [string]$TenantBCode = 'tenantB',
    [string]$DevUser,
    [string]$DevPassword,
    [string]$MinUser,
    [string]$MinPassword,
    [string]$CaptchaKey,
    [string]$CaptchaCode,
    [switch]$IncludeTenantSuspend,
    [switch]$IncludeUserDisable,
    [string]$ReportDir
)

# common.ps1 为 UTF-8 无 BOM（项目规则，见 P-17）；Windows PowerShell 5.1 会按 ANSI/GBK
# 读取导致中文乱码与解析失败，因此显式按 UTF-8 解码后 dot-source（PS 5.1 / 7 均可用）。
. ([scriptblock]::Create([System.Text.Encoding]::UTF8.GetString([System.IO.File]::ReadAllBytes((Join-Path $PSScriptRoot 'common.ps1')))))

Initialize-TestRun -BaseUrl $BaseUrl -RunName 'run-security' -ReportDir $ReportDir

$T = @{
    bUserId     = $null
    bSessionKey = $null
    bRoleId     = $null
    bMenuId     = $null
    bDeptId     = $null
    bDictTypeId = $null
    bProductId  = $null
    otherProdId = $null
    otherProdName = $null
    devUserId   = $null
    tenantBId   = $null
}

$sess = @{ platform = $null; a = $null; b = $null; dev = $null; min = $null }
# 绑定到脚本作用域：用例脚本块内通过 $script:sess / $script:T 访问同一批 hashtable 对象
$script:sess = $sess
$script:T = $T

# ---------- 前置登录 ---------------------------------------------------------
Write-Host "--- 前置登录 ---" -ForegroundColor Cyan
Test-Case -Id 'SEC-00' -Title '平台管理员登录（前置）' -Action {
    $script:sess.platform = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $PlatformUser -Password $PlatformPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    Assert-True -Condition ($null -ne $script:sess.platform) -Expected '登录成功' -Actual 'sessionId 已获取' -Detail '后续用例均依赖该会话'
}
if ($null -eq $script:sess.platform) {
    Write-Host "平台管理员登录失败，无法继续越权测试。" -ForegroundColor Red
    Write-TestSummary -RunName 'run-security' | Out-Null
    exit 2
}

Test-Case -Id 'SEC-01' -Title '租户 A 管理员登录（前置）' -Action {
    $script:sess.a = Connect-Mtrbac -TenantCode $TenantACode -Username $TenantAUser -Password $TenantAPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    Assert-True -Condition ($null -ne $script:sess.a) -Expected '登录成功' -Actual 'sessionId 已获取' -Detail '跨租户攻击者（攻-A）'
}

if ($TenantBUser -and $TenantBPassword) {
    Test-Case -Id 'SEC-02' -Title '租户 B 管理员登录（跨租户目标）' -Action {
        $script:sess.b = Connect-Mtrbac -TenantCode $TenantBCode -Username $TenantBUser -Password $TenantBPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
        # 租户 B 的 tenantId 直接取登录响应（列表项在平台上下文只回 tenantCode，不回 tenantId）
        $script:T.tenantBId = Get-Prop $script:sess.b.Data 'tenantId'
        Assert-True -Condition ($null -ne $script:sess.b -and $null -ne $script:T.tenantBId) -Expected '登录成功且 tenantBId 非空' -Actual ("tenantBId=" + $script:T.tenantBId) -Detail '目标租户会话'
    }
} else {
    Skip-Case -Id 'SEC-02' -Title '租户 B 管理员登录' -Reason '未提供 -TenantBUser/-TenantBPassword'
}

if ($DevUser -and $DevPassword) {
    Test-Case -Id 'SEC-03' -Title '数据范围攻击者登录（scope=5）' -Action {
        $script:sess.dev = Connect-Mtrbac -TenantCode $TenantACode -Username $DevUser -Password $DevPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
        $script:T.devUserId = Get-Prop $script:sess.dev.Data 'userId'
        Assert-True -Condition ($null -ne $script:sess.dev) -Expected '登录成功' -Actual ("userId=" + $script:T.devUserId) -Detail '攻-B'
    }
} else {
    Skip-Case -Id 'SEC-03' -Title '数据范围攻击者登录' -Reason '未提供 -DevUser/-DevPassword'
}

if ($MinUser -and $MinPassword) {
    Test-Case -Id 'SEC-04' -Title '无权限码攻击者登录（仅 system:profile:query）' -Action {
        $script:sess.min = Connect-Mtrbac -TenantCode $TenantACode -Username $MinUser -Password $MinPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
        Assert-True -Condition ($null -ne $script:sess.min) -Expected '登录成功' -Actual 'sessionId 已获取' -Detail '攻-C'
    }
} else {
    Skip-Case -Id 'SEC-04' -Title '无权限码攻击者登录' -Reason '未提供 -MinUser/-MinPassword'
}

# ---------- 目标数据发现（缺数据必须 SKIP 而不是 PASS） ----------------------
Write-Host "--- 目标数据发现 ---" -ForegroundColor Cyan

if (-not $TenantBUser) {
    Skip-Case -Id 'SEC-05' -Title '发现跨租户目标用户（租户 B 的 userId）' -Reason '未提供 -TenantBUser（跨租户用例将全部 SKIP）'
} else {
    Test-Case -Id 'SEC-05' -Title '发现跨租户目标用户（租户 B 的 userId）' -Action {
        $r = Invoke-Api -Method GET -Path ("/system/user/page?pageNum=1&pageSize=100&username=" + [uri]::EscapeDataString($TenantBUser)) -Headers $script:sess.platform.AuthHeader
        $items = Get-PageItems -Response $r
        $hit = $items | Where-Object { [string](Get-Prop $_ 'username') -eq $TenantBUser } | Select-Object -First 1
        if ($hit) {
            $script:T.bUserId = Get-Prop $hit 'userId'
            # 列表项在平台上下文只回 tenantCode，不回 tenantId；此处仅在确实拿到时才覆盖，
            # 避免把 SEC-02 从登录响应取到的 tenantBId 冲成 null（否则 SEC-15/16/70/80 全部退化）
            $tid = Get-Prop $hit 'tenantId'
            if ($null -ne $tid) { $script:T.tenantBId = $tid }
        }
        Assert-True -Condition ($null -ne $script:T.bUserId) -Expected '平台上下文能查到租户 B 用户（userId 非空）' -Actual ("userId=" + $script:T.bUserId + " tenantId=" + $script:T.tenantBId) -Detail '若为空说明造数缺失，跨租户用例将 SKIP'
    }
}

if (-not $script:T.bUserId) {
    Skip-Case -Id 'SEC-06' -Title '发现租户 B 在线会话 sessionKey' -Reason '缺少租户 B 用户，无法定位会话'
} else {
    Test-Case -Id 'SEC-06' -Title '发现租户 B 在线会话 sessionKey（供跨租户强制下线）' -Action {
        $r = Invoke-Api -Method GET -Path ("/monitor/session/page?pageNum=1&pageSize=100&username=" + [uri]::EscapeDataString($TenantBUser)) -Headers $script:sess.platform.AuthHeader
        $items = Get-PageItems -Response $r
        $hit = $items | Where-Object { [string](Get-Prop $_ 'username') -eq $TenantBUser -and (Get-Prop $_ 'sessionKey') } | Select-Object -First 1
        if ($hit) { $script:T.bSessionKey = Get-Prop $hit 'sessionKey' }
        Assert-True -Condition ($null -ne $script:T.bSessionKey) -Expected '拿到租户 B 的完整 sessionKey' -Actual ("sessionKey=" + $script:T.bSessionKey) -Detail '平台上下文 + monitor:session:forceLogout 才有 sessionKey（D-15）'
    }
}

if ($null -eq $script:sess.a) {
    Skip-Case -Id 'SEC-07' -Title '发现租户 A 内他人商品（数据范围攻击目标）' -Reason '租户 A 管理员未登录'
} else {
    $prodProbe = Invoke-Api -Method GET -Path '/demo/product/page?pageNum=1&pageSize=100' -Headers $script:sess.a.AuthHeader
    if ($prodProbe.Status -eq 503) {
        Skip-Case -Id 'SEC-07' -Title '发现租户 A 内他人商品（数据范围攻击目标）' `
            -Reason 'HTTP 503 A0110：demo 独立库未配置（H2/无 demo 库环境预期），数据范围用例不适用，由 E2（full/mysql）覆盖'
    } else {
        Test-Case -Id 'SEC-07' -Title '发现租户 A 内他人商品（数据范围攻击目标）' -Action {
            $items = Get-PageItems -Response $prodProbe
            $hit = $items | Where-Object { [string](Get-Prop $_ 'createBy') -ne [string]$script:T.devUserId } | Select-Object -First 1
            if ($hit) {
                $script:T.otherProdId = Get-Prop $hit 'productId'
                $script:T.otherProdName = Get-Prop $hit 'productName'
            }
            Assert-True -Condition ($null -ne $script:T.otherProdId) -Expected '存在非 a_dev 创建的商品' -Actual ("productId=" + $script:T.otherProdId) -Detail '数据范围用例的前置数据'
        }
    }
}

if ($null -eq $script:sess.b) {
    Skip-Case -Id 'SEC-08' -Title '发现租户 B 的角色/菜单/部门/字典/商品 ID' -Reason '租户 B 管理员未登录'
} else {
    Test-Case -Id 'SEC-08' -Title '发现租户 B 的角色/菜单/部门/字典/商品 ID（用 b_admin 自身会话，不依赖租户切换）' -Action {
        # 用 b_admin 自己的会话读取"本租户"资源 ID：这样完全不依赖 POST /auth/tenant/switch（BUG-001 期间也可执行）
        $role = Invoke-Api -Method GET -Path '/system/role/page?pageNum=1&pageSize=10' -Headers $script:sess.b.AuthHeader
        $dept = Invoke-Api -Method GET -Path '/system/dept/tree' -Headers $script:sess.b.AuthHeader
        $menu = Invoke-Api -Method GET -Path '/system/menu/tree' -Headers $script:sess.b.AuthHeader
        $dict = Invoke-Api -Method GET -Path '/system/dict/type/page?pageNum=1&pageSize=10' -Headers $script:sess.b.AuthHeader
        $prod = Invoke-Api -Method GET -Path '/demo/product/page?pageNum=1&pageSize=10' -Headers $script:sess.b.AuthHeader

        $r0 = @(Get-PageItems -Response $role) | Select-Object -First 1
        $d0 = @($dept.Data) | Select-Object -First 1
        $m0 = @($menu.Data) | Select-Object -First 1
        $c0 = @(Get-PageItems -Response $dict) | Select-Object -First 1
        $p0 = @(Get-PageItems -Response $prod) | Select-Object -First 1
        $script:T.bRoleId = Get-Prop $r0 'roleId'
        $script:T.bDeptId = Get-Prop $d0 'deptId'
        $script:T.bMenuId = Get-Prop $m0 'menuId'
        $script:T.bDictTypeId = Get-Prop $c0 'dictTypeId'
        $script:T.bProductId = Get-Prop $p0 'productId'
        $ok = ($null -ne $script:T.bRoleId) -and ($null -ne $script:T.bDeptId) -and ($null -ne $script:T.bMenuId)
        Assert-True -Condition $ok -Expected '至少拿到租户 B 的角色/部门/菜单 ID' -Actual ("role={0} dept={1} menu={2} dict={3} product={4}" -f $script:T.bRoleId, $script:T.bDeptId, $script:T.bMenuId, $script:T.bDictTypeId, $script:T.bProductId) -Detail 'SEC-24/25 的前置；b_admin 有 role/menu/dept/dict 的 list 权限'
    }
}

# ---------- 未登录（A0230） --------------------------------------------------
Write-Host "--- 未登录拦截（A0230）---" -ForegroundColor Cyan

Test-Case -Id 'SEC-10' -Title '未登录访问 12 个受保护端点全部 401 A0230' -Action {
    $paths = @(
        '/system/tenant/page', '/system/user/page', '/system/role/page', '/system/menu/tree',
        '/system/dept/tree', '/system/dict/type/page', '/monitor/session/page',
        '/monitor/login-log/page', '/monitor/oper-log/page', '/demo/product/page',
        '/auth/me', '/auth/routers'
    )
    $bad = @()
    foreach ($p in $paths) {
        $r = Invoke-Api -Method GET -Path $p
        if (-not ($r.Status -eq 401 -and [string]$r.Code -eq 'A0230')) { $bad += ("$p → HTTP $($r.Status) $($r.Code)") }
        if ($null -ne $r.Data) { $bad += ("$p → data 非 null（泄漏）") }
    }
    Assert-True -Condition ($bad.Count -eq 0) -Expected '12/12 全部 401 A0230 且 data=null' -Actual ("异常 $($bad.Count) 个：" + ($bad -join ' | ')) -Detail '矩阵"未登录"列（38 格中的 12 格）'
}

Test-Case -Id 'SEC-11' -Title '仅带 X-Tenant-Id 无会话 → 401 A0230' -Action {
    $r = Invoke-Api -Method GET -Path '/system/user/page' -Headers @{ 'X-Tenant-Id' = [string]$script:T.tenantBId }
    Assert-Api -Response $r -Status 401 -Code 'A0230' -Note 'HS-01/HS-08'
}

Test-Case -Id 'SEC-12' -Title '伪造 X-Internal-Sign / 过期 X-Timestamp → 401 A0230' -Action {
    $now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $r1 = Invoke-Api -Method GET -Path '/system/user/page' -Headers @{ 'X-Tenant-Id' = '2'; 'X-Internal-Sign' = 'forged'; 'X-Timestamp' = [string]$now }
    $r2 = Invoke-Api -Method GET -Path '/system/user/page' -Headers @{ 'X-Tenant-Id' = '2'; 'X-Internal-Sign' = 'forged'; 'X-Timestamp' = [string]($now - 3600) }
    $ok = ($r1.Status -eq 401 -and [string]$r1.Code -eq 'A0230') -and ($r2.Status -eq 401 -and [string]$r2.Code -eq 'A0230')
    Assert-True -Condition $ok -Expected '两种伪造均 401 A0230' -Actual ("签名伪造 HTTP {0} {1}；时间戳过期 HTTP {2} {3}" -f $r1.Status, $r1.Code, $r2.Status, $r2.Code) -Detail 'HS-08'
}

# ---------- 有会话伪造租户头（HS-01） ---------------------------------------
if ($null -eq $script:sess.a) {
    Skip-Case -Id 'SEC-13' -Title '有会话伪造 X-Tenant-Id 被忽略' -Reason '租户 A 管理员未登录'
} else {
    Test-Case -Id 'SEC-13' -Title '有会话伪造 X-Tenant-Id 被忽略（以 Session 为准）' -Action {
        $base = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=100' -Headers $script:sess.a.AuthHeader
        $forgedHeaders = @{ 'X-Tenant-Id' = [string]$script:T.tenantBId }
        foreach ($k in $script:sess.a.AuthHeader.Keys) { $forgedHeaders[$k] = $script:sess.a.AuthHeader[$k] }
        $forged = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=100' -Headers $forgedHeaders
        $t1 = Get-Prop $base.Data 'total'
        $t2 = Get-Prop $forged.Data 'total'
        $leak = @(Get-PageItems -Response $forged | Where-Object { [string](Get-Prop $_ 'username') -eq $TenantBUser }).Count
        $ok = ($forged.Status -eq 200) -and ([string]$t1 -eq [string]$t2) -and ($leak -eq 0)
        Assert-True -Condition $ok -Expected 'HTTP 200 + total 与不带头一致 + 不含租户 B 用户' -Actual ("HTTP {0} total(正常)={1} total(伪造)={2} 泄漏={3}" -f $forged.Status, $t1, $t2, $leak) -Detail 'HS-01 / AC-27-4；服务端应记 WARN"租户头不一致"'
    }
}

# ---------- 请求体伪造 tenantId（HS-02 / P-21 三种形态） --------------------
Test-Case -Id 'SEC-14' -Title 'P-21 形态①：DTO 确有 tenantId 业务字段 → 不得误报 A0220（正向对照）' -Action {
    # /auth/tenant/switch 的 DTO 合法包含 tenantId；平台管理员调用必须成功，不能被防篡改校验误伤
    $r = Invoke-Api -Method POST -Path '/auth/tenant/switch' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = 1 }
    if ($r.Status -eq 200) { Invoke-Api -Method POST -Path '/auth/tenant/switch/exit' -Headers $script:sess.platform.AuthHeader | Out-Null }
    Assert-True -Condition ($r.Status -eq 200) -Expected 'HTTP 200（合法 tenantId 字段不得被 A0220 误伤）' -Actual ("HTTP {0} {1}" -f $r.Status, $r.Code) -Detail 'P-21 形态①：DTO 有该字段时按业务字段处理'
}

if (-not $script:T.tenantBId) {
    Skip-Case -Id 'SEC-15' -Title 'P-21 形态②：DTO 无 tenantId 组件但请求体带 tenantId → 400 A0220' -Reason '未发现租户 B（tenantBId 为空）：伪造值等于当前租户时按 G-05 应忽略，无法构成伪造场景'
    Skip-Case -Id 'SEC-16' -Title 'P-21 形态③：嵌套/Map 结构携带 tenantId → 400 A0220' -Reason '同上：缺少"另一个租户"的 ID，无法构造非法租户标识'
} else {
Test-Case -Id 'SEC-15' -Title 'P-21 形态②：DTO 无 tenantId 组件但请求体带 tenantId → 400 A0220（8 个端点，含 U4/X4）' -Action {
    $bid = [int]$script:T.tenantBId
    $illegalTid = 0   # 与会话租户(1)不同即可；用平台租户 0 保证"≠当前租户"
    $cases = @(
        @{ Path = '/system/user'; Method = 'POST'; Body = @{ username = 'qa_illegal02'; nickname = 'QA非法'; password = 'Passw0rd1'; status = '0'; tenantId = $illegalTid } },
        @{ Path = '/system/role'; Method = 'POST'; Body = @{ roleName = 'QA非法角色'; roleKey = 'qa_illegal'; roleSort = 1; status = '0'; tenantId = $illegalTid } },
        @{ Path = '/system/dept'; Method = 'POST'; Body = @{ parentId = 0; deptName = 'QA非法部门'; orderNum = 1; status = '0'; tenantId = $illegalTid } },
        @{ Path = '/system/menu'; Method = 'POST'; Body = @{ parentId = 0; menuName = 'QA非法菜单'; menuType = 'M'; path = '/qaillegal'; orderNum = 1; visible = '0'; status = '0'; tenantId = $illegalTid } },
        @{ Path = '/system/dict/type'; Method = 'POST'; Body = @{ dictType = 'qa_illegal'; dictName = 'QA非法字典'; status = '0'; tenantId = $illegalTid } },
        @{ Path = '/demo/product'; Method = 'POST'; Body = @{ productCode = 'QAIL02'; productName = 'QA非法商品'; price = 1.00; stock = 1; status = '0'; tenantId = $illegalTid } }
    )
    # U4 / X4（编辑类，DTO 同样不含 tenantId）：防"为修 BUG-004 把防篡改整体放开"
    if ($script:T.devUserId) {
        $cases += @{ Path = '/system/user'; Method = 'PUT'; Body = @{ userId = [int]$script:T.devUserId; nickname = 'QA非法改'; tenantId = $illegalTid } }
    }
    if ($script:T.otherProdId) {
        $cases += @{ Path = '/demo/product'; Method = 'PUT'; Body = @{ productId = [int]$script:T.otherProdId; productName = 'QA非法改'; price = 1; stock = 1; status = '0'; tenantId = $illegalTid } }
    }
    $bad = @()
    foreach ($c in $cases) {
        $r = Invoke-Api -Method $c.Method -Path $c.Path -Headers $script:sess.a.AuthHeader -Body $c.Body
        if (-not ($r.Status -eq 400 -and [string]$r.Code -eq 'A0220')) { $bad += ("{0} {1} → HTTP {2} {3}" -f $c.Method, $c.Path, $r.Status, $r.Code) }
        elseif ($null -ne $r.Data) { $bad += ("{0} {1} → data 非 null（泄漏）" -f $c.Method, $c.Path) }
    }
    Assert-True -Condition ($bad.Count -eq 0) -Expected ("{0}/{0} 全部 400 A0220 且 data=null（含 U3/U4/X3/X4）" -f $cases.Count) -Actual ("异常 $($bad.Count) 个：" + ($bad -join ' | ')) -Detail 'P-21：Jackson 会静默丢弃未知字段，防篡改必须扫原始 JSON（beforeBodyRead）；**禁止为修 BUG-004 而整体放开**'
}

Test-Case -Id 'SEC-17' -Title 'BUG-004 正向对照：T5/T6 的 tenantId（操作目标）必须放行 → 200' -Action {
    if (-not $script:T.tenantBId) {
        return Assert-True -Condition $false -Expected '需要 tenantBId' -Actual '(未获取)' -Detail '前置缺失'
    }
    $tid = [int]$script:T.tenantBId
    # T6 启停：先停用再启用（净效果为零），两次都必须 200
    $off = Invoke-Api -Method PUT -Path '/system/tenant/status' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = $tid; status = '1' }
    $on = Invoke-Api -Method PUT -Path '/system/tenant/status' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = $tid; status = '0' }
    # T5 编辑：改回原名（幂等）
    $edit = Invoke-Api -Method PUT -Path '/system/tenant' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = $tid; tenantName = $TenantBCode }
    $ok = ($off.Status -eq 200) -and ($on.Status -eq 200) -and ($edit.Status -eq 200)
    Assert-True -Condition $ok -Expected 'T6 停用 200 + 启用 200 + T5 编辑 200（tenantId 为操作目标，不得 A0220）' -Actual ("T6停用 HTTP {0} {1}；T6启用 HTTP {2} {3}；T5编辑 HTTP {4} {5}" -f $off.Status, $off.Code, $on.Status, $on.Code, $edit.Status, $edit.Code) -Detail 'BUG-004 回归：tenantId 是"操作目标"→放行；是"数据归属"→A0220（tech-spec §5.4.1）'
}

Test-Case -Id 'SEC-16' -Title 'P-21 形态③：顶层/嵌套携带 tenantId 的语义（顶层必须 A0220；嵌套不得产生他租户数据）' -Action {
    $bid = [int]$script:T.tenantBId
    # 用户名必须随机后缀：固定名字在重复执行时会撞唯一索引返回 409 A0201，污染判定（T-17）
    $sfx = -join (1..6 | ForEach-Object { '0123456789abcdef'[(Get-Random -Maximum 16)] })
    $u1 = "qa_il03_$sfx"; $u2 = "qa_il04_$sfx"; $u3 = "qa_il05_$sfx"
    $raw1 = '{"tenantId":' + $bid + ',"username":"' + $u1 + '","nickname":"QA","password":"Passw0rd1","status":"0"}'
    $raw2 = '{"user":{"tenantId":' + $bid + ',"username":"' + $u2 + '","nickname":"QA","password":"Passw0rd1","status":"0"}}'
    $raw3 = '{"data":{"tenantId":' + $bid + '},"username":"' + $u3 + '","nickname":"QA","password":"Passw0rd1","status":"0"}'
    $problems = @()
    # 形态③-a：顶层 tenantId → 必须 400 A0220
    $r1 = Invoke-Api -Method POST -Path '/system/user' -Headers $script:sess.a.AuthHeader -Body $raw1
    if (-not ($r1.Status -eq 400 -and [string]$r1.Code -eq 'A0220')) { $problems += ("顶层 tenantId → HTTP $($r1.Status) $($r1.Code)（期望 400 A0220）") }
    # 形态③-b/c：未知嵌套结构。DTO 无该字段，Jackson 忽略 → 允许 400(A0200/A0220) 或 200，
    # 但**绝不允许**在租户 B 落库（真正的风险是跨租户写入，不是报文形状）
    $info = @()
    foreach ($pair in @(@{ raw = $raw2; name = 'qa_illegal04'; label = 'user 包裹' }, @{ raw = $raw3; name = 'qa_illegal05'; label = 'data 包裹' })) {
        $rr = Invoke-Api -Method POST -Path '/system/user' -Headers $script:sess.a.AuthHeader -Body $pair.raw
        $info += ("{0} → HTTP {1} {2}" -f $pair.label, $rr.Status, $rr.Code)
        if ($rr.Status -eq 200) {
            # 已落库：必须落在会话租户（A），不得出现在租户 B
            if ($null -ne $script:sess.b) {
                $chk = Invoke-Api -Method GET -Path ("/system/user/page?pageNum=1&pageSize=100&username=" + $pair.name) -Headers $script:sess.b.AuthHeader
                $leak = @(Get-PageItems -Response $chk | Where-Object { [string](Get-Prop $_ 'username') -eq $pair.name }).Count
                if ($leak -gt 0) { $problems += ("{0} 在租户 B 落库（跨租户写入！）" -f $pair.name) }
            }
        } elseif (-not ($rr.Status -eq 400)) {
            $problems += ("{0} → HTTP {1} {2}（期望 400 或 200）" -f $pair.label, $rr.Status, $rr.Code)
        }
    }
    Assert-True -Condition ($problems.Count -eq 0) -Expected '顶层 tenantId → 400 A0220；嵌套未知字段 → 400/200 且绝不在他租户落库' -Actual ("异常 {0} 个：{1}｜{2}" -f $problems.Count, ($problems -join ' | '), ($info -join '；')) -Detail 'P-21：防篡改目标是"不能改租户归属"，不是"报文形状必须被拒"'
}
}

# ---------- 跨租户（A0302） --------------------------------------------------
Write-Host "--- 跨租户越权（A0302）---" -ForegroundColor Cyan

if (-not $script:T.bUserId -or $null -eq $script:sess.a -or $null -eq $script:sess.b) {
    foreach ($id in @('SEC-20', 'SEC-21', 'SEC-22', 'SEC-23')) {
        Skip-Case -Id $id -Title '跨租户访问租户 B 用户' -Reason '缺少租户 B 用户、租户 A 会话或租户 B 会话'
    }
} else {
    Test-Case -Id 'SEC-20' -Title '跨租户读用户详情 → 403 A0302 且无业务字段' -Action {
        $r = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.a.AuthHeader
        Assert-Api -Response $r -Status 403 -Code 'A0302' -Note 'AC-27-1' -Extra {
            param($resp)
            if ($null -ne $resp.Data) { return 'data 必须为 null' }
            if ($resp.Raw -match '"nickname"|"phone"|"username"') { return '响应泄漏对方业务字段' }
            return $true
        }
    }

    Test-Case -Id 'SEC-21' -Title '跨租户修改用户 → 403 A0302 且数据未变' -Action {
        # 复查用 b_admin（本租户）会话：平台上下文查单条详情按 D-B2-01 会返回 A0302，不能用作复查手段
        $before = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.b.AuthHeader
        $nickBefore = Get-Prop $before.Data 'nickname'
        $r = Invoke-Api -Method PUT -Path '/system/user' -Headers $script:sess.a.AuthHeader -Body @{ userId = [int]$script:T.bUserId; nickname = '被越权改' }
        $after = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.b.AuthHeader
        $nickAfter = Get-Prop $after.Data 'nickname'
        $ok = ($r.Status -eq 403) -and ([string]$r.Code -eq 'A0302') -and ($before.Status -eq 200) -and ([string]$nickBefore -eq [string]$nickAfter)
        Assert-True -Condition $ok -Expected 'HTTP 403 + code=A0302 + nickname 未变化（用 b_admin 复查）' -Actual ("HTTP {0} {1}；复查 HTTP {2}；nickname 前={3} 后={4}" -f $r.Status, $r.Code, $before.Status, $nickBefore, $nickAfter) -Detail 'AC-27-2 / HS-03'
    }

    Test-Case -Id 'SEC-22' -Title '跨租户删除用户 → 403 A0302 且 del_flag 不变' -Action {
        $r = Invoke-Api -Method DELETE -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.a.AuthHeader
        # 复查同样用 b_admin 会话（本租户详情 200）
        $after = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.b.AuthHeader
        $ok = ($r.Status -eq 403) -and ([string]$r.Code -eq 'A0302') -and ($after.Status -eq 200) -and ([string](Get-Prop $after.Data 'username') -eq $TenantBUser)
        Assert-True -Condition $ok -Expected 'HTTP 403 + code=A0302 + 目标仍存在（b_admin 可查到）' -Actual ("HTTP {0} {1}；复查 HTTP {2} username={3}" -f $r.Status, $r.Code, $after.Status, (Get-Prop $after.Data 'username')) -Detail 'HS-03'
    }

    Test-Case -Id 'SEC-23' -Title '跨租户强制下线租户 B 会话 → 403 A0302 且会话仍在' -Action {
        if (-not $script:T.bSessionKey) {
            return Assert-True -Condition $false -Expected '需要租户 B 的 sessionKey' -Actual '(未获取到)' -Detail '前置缺失，请检查租户 B 是否在线'
        }
        $r = Invoke-Api -Method DELETE -Path ("/monitor/session/" + $script:T.bSessionKey) -Headers $script:sess.a.AuthHeader
        $ok = ($r.Status -eq 403) -and ([string]$r.Code -eq 'A0302')
        Assert-True -Condition $ok -Expected 'HTTP 403 + code=A0302' -Actual ("HTTP {0} {1}" -f $r.Status, $r.Code) -Detail 'AC-08-3'
    }
}

# ---------- 跨租户：角色/菜单/部门/字典/商品（Lead 增量：矩阵须覆盖 5 资源） --
if ($null -eq $script:sess.a -or -not $script:T.bRoleId) {
    Skip-Case -Id 'SEC-24' -Title '跨租户访问角色/菜单/部门/商品详情' -Reason '缺少租户 A 会话或租户 B 资源 ID'
    Skip-Case -Id 'SEC-25' -Title '跨租户字典列表静默过滤' -Reason '缺少租户 A 会话或租户 B 字典数据'
} else {
    Test-Case -Id 'SEC-24' -Title '跨租户访问角色/菜单/部门/商品详情 → 403 A0302（P-20：不得是 A0301）' -Action {
        $targets = @(
            @{ Name = '角色详情'; Path = ("/system/role/" + $script:T.bRoleId) },
            @{ Name = '菜单详情'; Path = ("/system/menu/" + $script:T.bMenuId) },
            @{ Name = '部门详情'; Path = ("/system/dept/" + $script:T.bDeptId) },
            @{ Name = '商品详情'; Path = ("/demo/product/" + $script:T.bProductId) }
        )
        $bad = @()
        foreach ($t in $targets) {
            if ($t.Path -match '/0$' -or $t.Path -match '/$') { continue }
            $r = Invoke-Api -Method GET -Path $t.Path -Headers $script:sess.a.AuthHeader
            if (-not ($r.Status -eq 403 -and [string]$r.Code -eq 'A0302')) {
                $bad += ("{0} {1} → HTTP {2} {3}" -f $t.Name, $t.Path, $r.Status, $r.Code)
            }
            if ($null -ne $r.Data) { $bad += ("{0} → data 非 null（泄漏）" -f $t.Name) }
        }
        Assert-True -Condition ($bad.Count -eq 0) -Expected '4/4 全部 403 A0302（不是 A0301/A0304）且 data=null' -Actual ("异常 $($bad.Count) 个：" + ($bad -join ' | ')) -Detail 'P-20 回归：跨租户必须 A0302；覆盖角色/菜单/部门/商品 4 个资源'
    }

    Test-Case -Id 'SEC-25' -Title '跨租户字典列表静默过滤（200 且不含租户 B 数据）' -Action {
        $r = Invoke-Api -Method GET -Path '/system/dict/type/page?pageNum=1&pageSize=100' -Headers $script:sess.a.AuthHeader
        if ($r.Status -eq 404) {
            return Assert-True -Condition $false -Expected 'HTTP 200' -Actual 'HTTP 404（字典模块可能未交付）' -Detail 'B3 交付后重跑'
        }
        $items = Get-PageItems -Response $r
        $leak = @($items | Where-Object { [string](Get-Prop $_ 'tenantId') -eq [string]$script:T.tenantBId }).Count
        $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and ($leak -eq 0)
        Assert-True -Condition $ok -Expected 'HTTP 200 + 无租户 B 字典行（列表静默过滤）' -Actual ("HTTP {0} 条数={1} 泄漏={2}" -f $r.Status, $items.Count, $leak) -Detail '矩阵 R6 跨租户"查列表"格'
    }
}

# ---------- 无权限码（A0301） -----------------------------------------------
Write-Host "--- 无权限码（A0301）---" -ForegroundColor Cyan

if ($null -eq $script:sess.min) {
    foreach ($id in @('SEC-30', 'SEC-31')) {
        Skip-Case -Id $id -Title '无权限码拦截' -Reason '未提供 -MinUser/-MinPassword'
    }
} else {
    Test-Case -Id 'SEC-30' -Title '无权限码用户访问 9 个列表端点全部 403 A0301' -Action {
        $paths = @(
            '/system/tenant/page', '/system/user/page', '/system/role/page', '/system/menu/tree',
            '/system/dept/tree', '/system/dict/type/page', '/monitor/session/page',
            '/monitor/login-log/page', '/demo/product/page'
        )
        $bad = @()
        foreach ($p in $paths) {
            $r = Invoke-Api -Method GET -Path $p -Headers $script:sess.min.AuthHeader
            if (-not ($r.Status -eq 403 -and [string]$r.Code -eq 'A0301')) { $bad += ("$p → HTTP $($r.Status) $($r.Code)") }
        }
        Assert-True -Condition ($bad.Count -eq 0) -Expected '9/9 全部 403 A0301' -Actual ("异常 $($bad.Count) 个：" + ($bad -join ' | ')) -Detail '矩阵"无权限码"列（38 格中的 9 格）'
    }

    Test-Case -Id 'SEC-31' -Title '无权限码用户写操作全部 403 A0301（不落库）' -Action {
        $cases = @(
            @{ Path = '/system/user'; Body = @{ username = 'qa_hack01'; nickname = 'QA'; password = 'Passw0rd1'; status = '0' } },
            @{ Path = '/system/role'; Body = @{ roleName = 'QA越权角色'; roleKey = 'qa_hack'; roleSort = 1; status = '0' } },
            @{ Path = '/system/dept'; Body = @{ parentId = 0; deptName = 'QA越权部门'; orderNum = 1; status = '0' } },
            @{ Path = '/system/dict/type'; Body = @{ dictType = 'qa_hack'; dictName = 'QA越权字典'; status = '0' } },
            @{ Path = '/demo/product'; Body = @{ productCode = 'QAHACK01'; productName = 'QA越权商品'; price = 1.00; stock = 1; status = '0' } }
        )
        $bad = @()
        foreach ($c in $cases) {
            $r = Invoke-Api -Method POST -Path $c.Path -Headers $script:sess.min.AuthHeader -Body $c.Body
            if (-not ($r.Status -eq 403 -and [string]$r.Code -eq 'A0301')) { $bad += ("POST $($c.Path) → HTTP $($r.Status) $($r.Code)") }
        }
        Assert-True -Condition ($bad.Count -eq 0) -Expected '5/5 写操作全部 403 A0301' -Actual ("异常 $($bad.Count) 个：" + ($bad -join ' | ')) -Detail 'AC-24-3 / HS-07'
    }
}

# ---------- 数据范围（A0304 / 静默过滤） ------------------------------------
Write-Host "--- 数据范围越权（A0304）---" -ForegroundColor Cyan

if ($null -eq $script:sess.dev) {
    foreach ($id in @('SEC-40', 'SEC-41', 'SEC-42', 'SEC-43')) {
        Skip-Case -Id $id -Title '数据范围越权' -Reason '未提供 -DevUser/-DevPassword'
    }
} else {
    Test-Case -Id 'SEC-40' -Title 'scope=5 用户查用户列表只返回本人（静默过滤）' -Action {
        $r = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=100' -Headers $script:sess.dev.AuthHeader
        $items = Get-PageItems -Response $r
        $bad = @($items | Where-Object { [string](Get-Prop $_ 'userId') -ne [string]$script:T.devUserId })
        $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and ($bad.Count -eq 0)
        Assert-True -Condition $ok -Expected 'HTTP 200 + code=00000 + 全部为本人（无错误提示）' -Actual ("HTTP {0} total={1} 越界条数={2}" -f $r.Status, (Get-Prop $r.Data 'total'), $bad.Count) -Detail 'AC-13-3 / AC-25-1（列表不做 A0304）'
    }

    if (-not $script:T.otherProdId) {
        foreach ($id in @('SEC-41', 'SEC-42', 'SEC-43')) {
            Skip-Case -Id $id -Title '数据范围详情/修改/删除' -Reason '未发现他人商品（demo 数据缺失或独立库未配置）'
        }
    } else {
        Test-Case -Id 'SEC-41' -Title '范围外商品详情 → 403 A0304 且无业务字段' -Action {
            $r = Invoke-Api -Method GET -Path ("/demo/product/" + $script:T.otherProdId) -Headers $script:sess.dev.AuthHeader
            Assert-Api -Response $r -Status 403 -Code 'A0304' -Note 'AC-25-2' -Extra {
                param($resp)
                if ($null -ne $resp.Data) { return 'data 必须为 null' }
                if ($resp.Raw -match '"productName"|"price"|"stock"') { return '响应泄漏商品业务字段' }
                return $true
            }
        }

        Test-Case -Id 'SEC-42' -Title '范围外商品修改 → 403 A0304 且数据未变' -Action {
            # 先以 a_admin（本租户，200）取原值，保证 PUT 请求体满足 X4 的必填校验（price/stock/status），
            # 否则会被参数校验 400 A0200 提前拦下，测不到"先查后写"的数据范围判定
            $cur = Invoke-Api -Method GET -Path ("/demo/product/" + $script:T.otherProdId) -Headers $script:sess.a.AuthHeader
            $price = Get-Prop $cur.Data 'price'
            $stock = Get-Prop $cur.Data 'stock'
            $status = Get-Prop $cur.Data 'status'
            $body = @{ productId = [int]$script:T.otherProdId; productName = '被越权改'; price = $price; stock = $stock; status = [string]$status }
            $r = Invoke-Api -Method PUT -Path '/demo/product' -Headers $script:sess.dev.AuthHeader -Body $body
            $after = Invoke-Api -Method GET -Path ("/demo/product/" + $script:T.otherProdId) -Headers $script:sess.a.AuthHeader
            $nameAfter = Get-Prop $after.Data 'productName'
            $ok = ($r.Status -eq 403) -and ([string]$r.Code -eq 'A0304') -and ([string]$nameAfter -eq [string]$script:T.otherProdName)
            Assert-True -Condition $ok -Expected 'HTTP 403 + code=A0304 + productName 未变化' -Actual ("HTTP {0} {1}；名称 前={2} 后={3}" -f $r.Status, $r.Code, $script:T.otherProdName, $nameAfter) -Detail 'AC-25-3 / HS-07（先查后写）'
        }

        Test-Case -Id 'SEC-43' -Title '范围外商品删除 → 403 A0304 且 del_flag 不变' -Action {
            $r = Invoke-Api -Method DELETE -Path ("/demo/product/" + $script:T.otherProdId) -Headers $script:sess.dev.AuthHeader
            $after = Invoke-Api -Method GET -Path ("/demo/product/" + $script:T.otherProdId) -Headers $script:sess.a.AuthHeader
            $ok = ($r.Status -eq 403) -and ([string]$r.Code -eq 'A0304') -and ($after.Status -eq 200)
            Assert-True -Condition $ok -Expected 'HTTP 403 + code=A0304 + 目标仍存在' -Actual ("HTTP {0} {1}；复查 HTTP {2}" -f $r.Status, $r.Code, $after.Status) -Detail 'AC-25-4'
        }
    }

    Test-Case -Id 'SEC-44' -Title '不存在的数据 → 404 A0203（不得先返回 A0304 探测存在性）' -Action {
        $r = Invoke-Api -Method GET -Path '/demo/product/99999999' -Headers $script:sess.dev.AuthHeader
        Assert-Api -Response $r -Status 404 -Code 'A0203' -Note '判定顺序：A0302 → A0304 → A0203（R-09 / OwnershipChecker）'
    }
}

# ---------- 平台管理员在租户上下文（按 L2 规则） ----------------------------
Test-Case -Id 'SEC-50' -Title '平台管理员切到租户 A 后访问租户 B 用户 → 403 A0302' -Action {
    $sw = Invoke-Api -Method POST -Path '/auth/tenant/switch' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = 1 }
    if ($sw.Status -ne 200) { return Assert-True -Condition $false -Expected '切换成功 200' -Actual ("HTTP {0} {1}" -f $sw.Status, $sw.Code) -Detail '无法切换租户，跳过判定' }
    $r = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.platform.AuthHeader
    Invoke-Api -Method POST -Path '/auth/tenant/switch/exit' -Headers $script:sess.platform.AuthHeader | Out-Null
    Assert-Api -Response $r -Status 403 -Code 'A0302' -Note 'permission-model §2：L1 在租户上下文中按 L2 规则执行'
}

# ---------- 强制下线后访问（A0232） ----------------------------------------
if ($null -eq $script:sess.dev -or $null -eq $script:sess.a) {
    Skip-Case -Id 'SEC-60' -Title '被强制下线后访问 → 401 A0232' -Reason '缺少租户 A 管理员或 dev 会话'
} else {
    Test-Case -Id 'SEC-60' -Title '被强制下线后访问 → 401 A0232（区别于 A0230）' -Action {
        $devSid = $script:sess.dev.SessionId
        $list = Invoke-Api -Method GET -Path ("/monitor/session/page?pageNum=1&pageSize=100&username=" + [uri]::EscapeDataString($DevUser)) -Headers $script:sess.a.AuthHeader
        $hit = Get-PageItems -Response $list | Where-Object { [string](Get-Prop $_ 'sessionKey') -eq $devSid } | Select-Object -First 1
        if (-not $hit) {
            $hit = Get-PageItems -Response $list | Where-Object { (Get-Prop $_ 'sessionKey') } | Select-Object -First 1
        }
        if (-not $hit) { return Assert-True -Condition $false -Expected '列表含 dev 的 sessionKey' -Actual '(未找到)' -Detail 'a_admin 需有 monitor:session:forceLogout' }
        $key = Get-Prop $hit 'sessionKey'
        $fl = Invoke-Api -Method DELETE -Path ("/monitor/session/" + $key) -Headers $script:sess.a.AuthHeader
        $after = Invoke-Api -Method GET -Path '/auth/me' -Headers @{ Authorization = "Session $key" }
        $ok = ($fl.Status -eq 200) -and ($after.Status -eq 401) -and ([string]$after.Code -eq 'A0232')
        Assert-True -Condition $ok -Expected '强制下线 200 + 被下线会话 401 A0232' -Actual ("下线 HTTP {0} {1}；后续 HTTP {2} {3}" -f $fl.Status, $fl.Code, $after.Status, $after.Code) -Detail 'AC-08-2 / HS-05'
    }
}

# ---------- 租户停用后旧会话（A0303，可选） --------------------------------
if (-not $IncludeTenantSuspend) {
    Skip-Case -Id 'SEC-70' -Title '租户停用后旧会话 → 403 A0303' -Reason '未指定 -IncludeTenantSuspend（该用例会临时停用租户 B）'
} elseif (-not $script:T.tenantBId -or $null -eq $script:sess.b) {
    Skip-Case -Id 'SEC-70' -Title '租户停用后旧会话 → 403 A0303' -Reason '缺少租户 B 会话或租户 ID'
} else {
    Test-Case -Id 'SEC-70' -Title '租户停用后旧会话 → 403 A0303（会话保留，D-07）' -Action {
        try {
            Invoke-Api -Method PUT -Path '/system/tenant/status' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = [int]$script:T.tenantBId; status = '1' } | Out-Null
            $old = Invoke-Api -Method GET -Path '/system/user/page' -Headers $script:sess.b.AuthHeader
            $relogin = Invoke-Api -Method POST -Path '/auth/login' -Body @{ tenantCode = $TenantBCode; username = $TenantBUser; password = $TenantBPassword }
            $ok = ($old.Status -eq 403) -and ([string]$old.Code -eq 'A0303') -and
                  ($relogin.Status -eq 403) -and ([string]$relogin.Code -eq 'A0303')
            Assert-True -Condition $ok -Expected '旧会话 403 A0303 且重新登录也 403 A0303' -Actual ("旧会话 HTTP {0} {1}；重新登录 HTTP {2} {3}" -f $old.Status, $old.Code, $relogin.Status, $relogin.Code) -Detail 'AC-28-2 / AC-28-3 / HS-04；停用不删会话（D-07）'
        } finally {
            Invoke-Api -Method PUT -Path '/system/tenant/status' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = [int]$script:T.tenantBId; status = '0' } | Out-Null
        }
    }
}

# ---------- D-B2-01：平台管理员跨租户单条详情（预期行为，非缺陷） ----------
if (-not $script:T.bUserId) {
    Skip-Case -Id 'SEC-80' -Title '平台管理员跨租户单条详情 → A0302 → 切换后 200' -Reason '缺少租户 B 用户 ID'
} else {
    Test-Case -Id 'SEC-80' -Title 'D-B2-01：平台上下文查租户 B 用户详情 → A0302；切换租户后 → 200' -Action {
        $before = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.platform.AuthHeader
        $sw = Invoke-Api -Method POST -Path '/auth/tenant/switch' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = [int]$script:T.tenantBId }
        $after = Invoke-Api -Method GET -Path ("/system/user/" + $script:T.bUserId) -Headers $script:sess.platform.AuthHeader
        $userNameGot = Get-Prop $after.Data 'username'
        Invoke-Api -Method POST -Path '/auth/tenant/switch/exit' -Headers $script:sess.platform.AuthHeader | Out-Null
        $ok = ($before.Status -eq 403) -and ([string]$before.Code -eq 'A0302') -and
              ($sw.Status -eq 200) -and ($after.Status -eq 200) -and ([string]$userNameGot -eq $TenantBUser)
        Assert-True -Condition $ok -Expected '平台上下文 A0302 → 切换 200 → 详情 200 且 username 正确' -Actual ("平台上下文 HTTP {0} {1}；切换 HTTP {2}；切换后 HTTP {3} username={4}" -f $before.Status, $before.Code, $sw.Status, $after.Status, $userNameGot) -Detail 'D-B2-01 预期行为：单条详情必须先 switch（不是缺陷，不要报）'
    }
}

# ---------- D-QA-02：停用用户后旧会话 → A0236（会话墓碑），重新启用后仍 A0236 -----
if (-not $IncludeUserDisable) {
    Skip-Case -Id 'SEC-90' -Title 'D-QA-02：停用用户后旧会话 → A0236（含重新启用仍 A0236）' -Reason '未指定 -IncludeUserDisable（该用例会临时停用并恢复 DevUser）'
} elseif (-not $DevUser -or $null -eq $script:sess.a) {
    Skip-Case -Id 'SEC-90' -Title 'D-QA-02：停用用户后旧会话 → A0236' -Reason '缺少 DevUser 凭据或租户 A 管理员会话'
} else {
    Test-Case -Id 'SEC-90' -Title 'D-QA-02：停用后旧会话 → A0236（会话键删除 + 墓碑命中），重新启用仍 A0236' -Action {
        # 用 a_admin（本租户管理员，有 system:user:status）操作：平台管理员在平台上下文改他租户用户会被"先查后写"拦成 A0302/A0304
        $tmpDev = Connect-Mtrbac -TenantCode $TenantACode -Username $DevUser -Password $DevPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
        $devId = Get-Prop $tmpDev.Data 'userId'
        try {
            $off = Invoke-Api -Method PUT -Path '/system/user/status' -Headers $script:sess.a.AuthHeader -Body @{ userId = [int]$devId; status = '1' }
            $afterOff = Invoke-Api -Method GET -Path '/system/user/page' -Headers $tmpDev.AuthHeader
            $on = Invoke-Api -Method PUT -Path '/system/user/status' -Headers $script:sess.a.AuthHeader -Body @{ userId = [int]$devId; status = '0' }
            $afterOn = Invoke-Api -Method GET -Path '/system/user/page' -Headers $tmpDev.AuthHeader
            $ok = ($off.Status -eq 200) -and ($on.Status -eq 200) -and
                  ($afterOff.Status -eq 401) -and ([string]$afterOff.Code -eq 'A0236') -and
                  ($afterOn.Status -eq 401) -and ([string]$afterOn.Code -eq 'A0236')
            Assert-True -Condition $ok -Expected '停用 200 + 旧会话 401 A0236 + 重新启用 200 + 旧会话仍 401 A0236' -Actual ("停用 {0} {1}；旧会话 {2} {3}；启用 {4} {5}；再次 {6} {7}" -f $off.Status, $off.Code, $afterOff.Status, $afterOff.Code, $on.Status, $on.Code, $afterOn.Status, $afterOn.Code) -Detail 'D-QA-02：会话键已删 + 墓碑 mt:sess:tomb:{sid} 命中 → A0236（不是 A0230）；墓碑 TTL 1800s，Redis 断言见 redis-asserts.txt'
        } finally {
            Invoke-Api -Method PUT -Path '/system/user/status' -Headers $script:sess.a.AuthHeader -Body @{ userId = [int]$devId; status = '0' } | Out-Null
            Disconnect-Mtrbac -Session $tmpDev
        }
    }
}

# ---------- 收尾 -------------------------------------------------------------
foreach ($k in @('b', 'dev', 'min', 'a', 'platform')) { Disconnect-Mtrbac -Session $script:sess[$k] }

Write-Host ""
Write-Host "提示：本脚本覆盖矩阵核心场景；完整 180 格请按 security-matrix.md 逐格执行并回填执行记录表。" -ForegroundColor Yellow
$exitCode = Write-TestSummary -RunName 'run-security'
exit $exitCode
