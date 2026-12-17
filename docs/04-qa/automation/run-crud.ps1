# =============================================================================
# run-crud.ps1 — G4 主链路 CRUD 脚本
# 链路：登录 → 建租户 → 切换租户 → 建部门（含祖先链）→ 建角色 → 授权菜单
#       → 设数据范围 → 建用户 → 用户登录 → 菜单可见 → 数据范围生效
#       → 改用户/角色/部门 → 重置密码 → 停用用户 → 删用户 → 删部门 → 停用并删除租户
# 特性：可重复执行（租户编码/用户名带随机后缀）、失败不中断、末尾汇总、自清理
# 用法（凭据一律参数传入）：
#   pwsh -NoProfile -File .\run-crud.ps1 -PlatformUser admin -PlatformPassword '***' -InitPassword 'Passw0rd1'
# 可选：
#   -NewPassword 'Passw0rd2'    （提供则执行"重置密码"用例）
#   -KeepData                   （保留造出的租户，便于人工查看；默认删除）
# 退出码：0 = 全部通过；1 = 有失败；2 = 前置不满足
# =============================================================================
#requires -Version 5.1
[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://127.0.0.1:8090/api',
    [Parameter(Mandatory)][string]$PlatformUser,
    [Parameter(Mandatory)][string]$PlatformPassword,
    [string]$PlatformTenantCode = 'platform',
    [Parameter(Mandatory)][string]$InitPassword,
    [string]$NewPassword,
    [string]$CaptchaKey,
    [string]$CaptchaCode,
    [switch]$KeepData,
    [string]$ReportDir
)

# common.ps1 为 UTF-8 无 BOM（项目规则，见 P-17）；Windows PowerShell 5.1 会按 ANSI/GBK
# 读取导致中文乱码与解析失败，因此显式按 UTF-8 解码后 dot-source（PS 5.1 / 7 均可用）。
. ([scriptblock]::Create([System.Text.Encoding]::UTF8.GetString([System.IO.File]::ReadAllBytes((Join-Path $PSScriptRoot 'common.ps1')))))

Initialize-TestRun -BaseUrl $BaseUrl -RunName 'run-crud' -ReportDir $ReportDir

# ---------- 造数标识（可重复执行的关键） ------------------------------------
$suffix    = -join (1..6 | ForEach-Object { '0123456789abcdef'[(Get-Random -Maximum 16)] })
$tenantCode = "qa$suffix"                  # 8 位，满足 ^[A-Za-z0-9_]{4,20}$
$tenantName = "QA-Tenant-$suffix"            # ASCII（PS 5.1 JSON 中文易乱码）
$deptRootName = "QA-HQ-$suffix"
$deptSubName  = "QA-Dev-$suffix"
$roleKey    = "qa_ops$suffix"              # 满足 ^[a-z][a-z0-9_]{1,99}$
$roleName   = "QA-Ops-$suffix"
$userName   = "qa_u$suffix"                # 9 位，满足 ^[A-Za-z0-9_]{3,30}$

$ctx = @{
    tenantId  = $null
    deptRoot  = $null
    deptSub   = $null
    roleId    = $null
    userId    = $null
    menuUserList = $null
    menuUserQuery = $null
    menuDeptList  = $null
    tenantDeleted = $false
    userDeleted   = $false
}
$sess = @{ platform = $null; tenantUser = $null }
# 绑定到脚本作用域：用例脚本块（Test-Case 的 -Action）内通过 $script: 访问同一批 hashtable
# 对象（hashtable 是引用类型，子作用域赋值属性即可回传）
$script:sess = $sess
$script:ctx = $ctx

Write-Host ("造数标识：tenantCode={0} userName={1} roleKey={2}" -f $tenantCode, $userName, $roleKey) -ForegroundColor Cyan

# ---------- 1. 登录 ---------------------------------------------------------
Test-Case -Id 'CR-01' -Title '平台管理员登录' -Action {
    $script:sess.platform = Connect-Mtrbac -TenantCode $PlatformTenantCode -Username $PlatformUser -Password $PlatformPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    Assert-True -Condition ($null -ne $script:sess.platform) -Expected '登录成功' -Actual 'sessionId 已获取' -Detail 'F-10'
}
if ($null -eq $script:sess.platform) {
    Write-Host "平台管理员登录失败，无法继续。" -ForegroundColor Red
    Write-TestSummary -RunName 'run-crud' | Out-Null
    exit 2
}

# ---------- 2. 建租户（含菜单副本与默认角色） -------------------------------
Test-Case -Id 'CR-02' -Title '新增租户并复制 63 菜单 + 3 默认角色' -Action {
    $body = @{ tenantCode = $tenantCode; tenantName = $tenantName; status = '0'; remark = 'G4 自动化造数' }
    $r = Invoke-Api -Method POST -Path '/system/tenant' -Headers $script:sess.platform.AuthHeader -Body $body
    if ($r.Status -eq 200 -and [string]$r.Code -eq '00000') {
        $script:ctx.tenantId = Get-Prop $r.Data 'tenantId'
        $menuCopy = Get-Prop $r.Data 'menuCopyCount'
        $roleCopy = Get-Prop $r.Data 'roleCopyCount'
        $rmCopy = Get-Prop $r.Data 'roleMenuCopyCount'
        Write-Host ("      menuCopyCount={0} roleCopyCount={1} roleMenuCopyCount={2}（seed v1.2：63 / 3 / 65）" -f $menuCopy, $roleCopy, $rmCopy) -ForegroundColor DarkGray
        $ok = ($menuCopy -eq 63) -and ($roleCopy -eq 3) -and ($rmCopy -eq 65)
        return Assert-True -Condition $ok -Expected 'HTTP 200 + menuCopyCount=63 + roleCopyCount=3 + roleMenuCopyCount=65' -Actual ("HTTP {0} menu={1} role={2} roleMenu={3}" -f $r.Status, $menuCopy, $roleCopy, $rmCopy) -Detail 'AC-02-1（与平台模板 63 菜单一致）'
    }
    return Assert-Api -Response $r -Status 200 -Code '00000' -Note 'AC-02-1'
}

if (-not $script:ctx.tenantId) {
    Write-Host "租户创建失败，后续用例无法执行（可能是唯一索引残留：检查 sys_tenant 是否有 $tenantCode）。" -ForegroundColor Red
    Disconnect-Mtrbac -Session $script:sess.platform
    Write-TestSummary -RunName 'run-crud' | Out-Null
    exit 2
}

Test-Case -Id 'CR-03' -Title '租户列表能查到新建租户' -Action {
    $r = Invoke-Api -Method GET -Path ("/system/tenant/page?pageNum=1&pageSize=10&tenantCode=" + [uri]::EscapeDataString($tenantCode)) -Headers $script:sess.platform.AuthHeader
    $hit = Get-PageItems -Response $r | Where-Object { [string](Get-Prop $_ 'tenantCode') -eq $tenantCode } | Select-Object -First 1
    Assert-True -Condition ($null -ne $hit) -Expected '列表含新租户' -Actual ("命中=" + ($null -ne $hit)) -Detail 'F-01'
}

Test-Case -Id 'CR-04' -Title '平台管理员切换到新租户上下文' -Action {
    $r = Invoke-Api -Method POST -Path '/auth/tenant/switch' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = [int]$script:ctx.tenantId }
    $cur = Get-Prop $r.Data 'currentTenantId'
    Assert-True -Condition ($r.Status -eq 200 -and [string]$cur -eq [string]$script:ctx.tenantId) -Expected 'HTTP 200 + currentTenantId=新租户' -Actual ("HTTP {0} {1} currentTenantId={2}" -f $r.Status, $r.Code, $cur) -Detail 'AC-F07-1'
}

# ---------- 3. 部门（含 ancestors 断言） ------------------------------------
Test-Case -Id 'CR-05' -Title '新增根部门（ancestors=0）' -Action {
    $r = Invoke-Api -Method POST -Path '/system/dept' -Headers $script:sess.platform.AuthHeader -Body @{ parentId = 0; deptName = $deptRootName; orderNum = 1; status = '0' }
    if ($r.Status -eq 200) {
        $script:ctx.deptRoot = Get-Prop $r.Data 'deptId'
        $anc = [string](Get-Prop $r.Data 'ancestors')
        return Assert-True -Condition ($anc -eq '0') -Expected 'HTTP 200 + ancestors=0' -Actual ("HTTP {0} deptId={1} ancestors={2}" -f $r.Status, $script:ctx.deptRoot, $anc) -Detail 'AC-11-1'
    }
    return Assert-Api -Response $r -Status 200 -Code '00000' -Note 'AC-11-1'
}

Test-Case -Id 'CR-06' -Title '新增子部门（ancestors=0,父ID）' -Action {
    $r = Invoke-Api -Method POST -Path '/system/dept' -Headers $script:sess.platform.AuthHeader -Body @{ parentId = [int]$script:ctx.deptRoot; deptName = $deptSubName; orderNum = 1; status = '0' }
    if ($r.Status -eq 200) {
        $script:ctx.deptSub = Get-Prop $r.Data 'deptId'
        $anc = [string](Get-Prop $r.Data 'ancestors')
        $expect = "0,$($script:ctx.deptRoot)"
        return Assert-True -Condition ($anc -eq $expect) -Expected "HTTP 200 + ancestors=$expect" -Actual ("HTTP {0} deptId={1} ancestors={2}" -f $r.Status, $script:ctx.deptSub, $anc) -Detail 'AC-11-1（祖先链服务端计算）'
    }
    return Assert-Api -Response $r -Status 200 -Code '00000' -Note 'AC-11-1'
}

# ---------- 4. 角色 + 授权 + 数据范围 ---------------------------------------
Test-Case -Id 'CR-07' -Title '新增角色（dataScope 固定 5）' -Action {
    $r = Invoke-Api -Method POST -Path '/system/role' -Headers $script:sess.platform.AuthHeader -Body @{ roleName = $roleName; roleKey = $roleKey; roleSort = 5; status = '0'; remark = 'G4 自动化' }
    if ($r.Status -eq 200) { $script:ctx.roleId = Get-Prop $r.Data 'roleId' }
    $detail = if ($script:ctx.roleId) { Invoke-Api -Method GET -Path ("/system/role/" + $script:ctx.roleId) -Headers $script:sess.platform.AuthHeader } else { $null }
    $scope = if ($detail) { [string](Get-Prop $detail.Data 'dataScope') } else { '' }
    Assert-True -Condition ($r.Status -eq 200 -and $scope -eq '5') -Expected 'HTTP 200 + dataScope=5' -Actual ("HTTP {0} roleId={1} dataScope={2}" -f $r.Status, $script:ctx.roleId, $scope) -Detail 'AC-18-1'
}

Test-Case -Id 'CR-08' -Title '在当前租户菜单树中定位用户/部门相关菜单 ID' -Action {
    $r = Invoke-Api -Method GET -Path '/system/menu/tree' -Headers $script:sess.platform.AuthHeader
    $nodes = @($r.Data)
    $script:ctx.menuUserList = Get-Prop (Find-NodeByPerms -Nodes $nodes -Perms 'system:user:list') 'menuId'
    $script:ctx.menuUserQuery = Get-Prop (Find-NodeByPerms -Nodes $nodes -Perms 'system:user:query') 'menuId'
    $script:ctx.menuDeptList = Get-Prop (Find-NodeByPerms -Nodes $nodes -Perms 'system:dept:list') 'menuId'
    $ok = ($null -ne $script:ctx.menuUserList) -and ($null -ne $script:ctx.menuUserQuery) -and ($null -ne $script:ctx.menuDeptList)
    Assert-True -Condition $ok -Expected '找到 system:user:list / system:user:query / system:dept:list 三个菜单副本' -Actual ("userList={0} userQuery={1} deptList={2}" -f $script:ctx.menuUserList, $script:ctx.menuUserQuery, $script:ctx.menuDeptList) -Detail 'AC-F36-1（新租户菜单副本 63 条）'
}

Test-Case -Id 'CR-09' -Title '给角色授权菜单（自动补齐祖先链）' -Action {
    $menuIds = @([int]$script:ctx.menuUserList, [int]$script:ctx.menuUserQuery, [int]$script:ctx.menuDeptList)
    $r = Invoke-Api -Method PUT -Path ("/system/role/" + $script:ctx.roleId + "/menus") -Headers $script:sess.platform.AuthHeader -Body @{ menuIds = $menuIds }
    $saved = @(Get-Prop $r.Data 'savedMenuIds')
    $hasAncestor = $saved.Count -gt $menuIds.Count
    Assert-True -Condition ($r.Status -eq 200 -and $saved.Count -ge $menuIds.Count) -Expected 'HTTP 200 + savedMenuIds ⊇ 提交集合（含自动补齐的祖先）' -Actual ("HTTP {0} 提交 {1} 条，保存 {2} 条，补齐祖先={3}" -f $r.Status, $menuIds.Count, $saved.Count, $hasAncestor) -Detail 'AC-20-1'
}

Test-Case -Id 'CR-10' -Title '设置角色数据范围=3（本部门）' -Action {
    $r = Invoke-Api -Method PUT -Path ("/system/role/" + $script:ctx.roleId + "/data-scope") -Headers $script:sess.platform.AuthHeader -Body @{ dataScope = '3' }
    $scope = [string](Get-Prop $r.Data 'dataScope')
    Assert-True -Condition ($r.Status -eq 200 -and $scope -eq '3') -Expected 'HTTP 200 + dataScope=3' -Actual ("HTTP {0} dataScope={1}" -f $r.Status, $scope) -Detail 'F-34 / AC-21-1 前置'
}

# ---------- 5. 用户 ---------------------------------------------------------
Test-Case -Id 'CR-11' -Title '新增用户（部门=子部门，绑定新角色）' -Action {
    $body = @{ username = $userName; nickname = "QA-User-$suffix"; password = $InitPassword; deptId = [int]$script:ctx.deptSub; roleIds = @([int]$script:ctx.roleId); status = '0' }
    $r = Invoke-Api -Method POST -Path '/system/user' -Headers $script:sess.platform.AuthHeader -Body $body
    if ($r.Status -eq 200) { $script:ctx.userId = Get-Prop $r.Data 'userId' }
    Assert-True -Condition ($r.Status -eq 200 -and $null -ne $script:ctx.userId) -Expected 'HTTP 200 + userId 非空' -Actual ("HTTP {0} userId={1}" -f $r.Status, $script:ctx.userId) -Detail 'AC-14-1（响应不含 password）'
}

Test-Case -Id 'CR-12' -Title '用户列表可查到新用户（含角色名）' -Action {
    $r = Invoke-Api -Method GET -Path ("/system/user/page?pageNum=1&pageSize=10&username=" + [uri]::EscapeDataString($userName)) -Headers $script:sess.platform.AuthHeader
    $hit = Get-PageItems -Response $r | Where-Object { [string](Get-Prop $_ 'username') -eq $userName } | Select-Object -First 1
    $roles = if ($hit) { @(Get-Prop $hit 'roleNames') } else { @() }
    Assert-True -Condition ($null -ne $hit -and $roles -contains $roleName) -Expected '列表含新用户且 roleNames 含新角色' -Actual ("命中={0} roleNames={1}" -f ($null -ne $hit), ($roles -join ',')) -Detail 'F-21'
}

# ---------- 6. 新用户登录 → 菜单可见 → 数据范围 ----------------------------
Test-Case -Id 'CR-13' -Title '新用户登录成功（同租户编码）' -Action {
    $script:sess.tenantUser = Connect-Mtrbac -TenantCode $tenantCode -Username $userName -Password $InitPassword -CaptchaKey $CaptchaKey -CaptchaCode $CaptchaCode
    Assert-True -Condition ($null -ne $script:sess.tenantUser) -Expected '登录成功' -Actual 'sessionId 已获取' -Detail 'AC-05-1（租户编码定位用户，D-05）'
}

if ($null -eq $script:sess.tenantUser) {
    Write-Host "新用户登录失败，跳过菜单/数据范围用例。" -ForegroundColor Yellow
} else {
    Test-Case -Id 'CR-14' -Title '权限码集合含 system:user:list 与 system:user:query' -Action {
        $r = Invoke-Api -Method GET -Path '/auth/perms' -Headers $script:sess.tenantUser.AuthHeader
        $codes = @($r.Data)
        $ok = ($codes -contains 'system:user:list') -and ($codes -contains 'system:user:query') -and (-not ($codes -contains 'system:user:add'))
        Assert-True -Condition $ok -Expected '含 user:list/user:query，不含 user:add' -Actual ("共 {0} 个：{1}" -f $codes.Count, ($codes -join ',')) -Detail 'AC-20-3（授权即生效，≤5s）'
    }

    Test-Case -Id 'CR-15' -Title '动态路由含"用户管理"菜单且不含 F 节点' -Action {
        $r = Invoke-Api -Method GET -Path '/auth/routers' -Headers $script:sess.tenantUser.AuthHeader
        $nodes = @($r.Data)
        # 路由节点（A5）**不含 perms 字段**，必须按 menuId 匹配（CR-08 已定位副本菜单 ID）
        $wantId = [string]$script:ctx.menuUserList
        $hit = $null
        $stack = New-Object System.Collections.Stack
        foreach ($n in $nodes) { if ($null -ne $n) { $stack.Push($n) } }
        while ($stack.Count -gt 0) {
            $n = $stack.Pop()
            if ($null -eq $n) { continue }
            if ([string](Get-Prop $n 'menuId') -eq $wantId) { $hit = $n; break }
            $ch = Get-Prop $n 'children'
            if ($ch) { foreach ($c in $ch) { if ($null -ne $c) { $stack.Push($c) } } }
        }
        $hasF = Test-TreeHasButtonNode -Nodes $nodes
        $ok = ($r.Status -eq 200) -and ($null -ne $hit) -and (-not $hasF)
        Assert-True -Condition $ok -Expected ("HTTP 200 + 树中含 menuId={0} 的用户管理菜单 + 无 menuType=F" -f $wantId) -Actual ("HTTP {0} 命中={1} 含F={2} 节点数={3}" -f $r.Status, ($null -ne $hit), $hasF, (Count-TreeNodes -Nodes $nodes)) -Detail 'AC-23-1（菜单可见）'
    }

    Test-Case -Id 'CR-16' -Title '数据范围=3 生效：列表 deptId 全部等于本人部门' -Action {
        $r = Invoke-Api -Method GET -Path '/system/user/page?pageNum=1&pageSize=100' -Headers $script:sess.tenantUser.AuthHeader
        $items = Get-PageItems -Response $r
        $bad = @($items | Where-Object { [string](Get-Prop $_ 'deptId') -ne [string]$script:ctx.deptSub -and (Get-Prop $_ 'deptId') })
        $ok = ($r.Status -eq 200) -and ($bad.Count -eq 0)
        Assert-True -Condition $ok -Expected 'HTTP 200 + 返回记录 deptId 全部=本人部门（本部门范围）' -Actual ("HTTP {0} total={1} 越界={2}" -f $r.Status, (Get-Prop $r.Data 'total'), $bad.Count) -Detail 'AC-13-2 / AC-25-5（数据范围生效）'
    }
}

# ---------- 7. 修改类 -------------------------------------------------------
Test-Case -Id 'CR-17' -Title '编辑用户昵称' -Action {
    $nickWant = "QA-User-Edit-$suffix"
    $r = Invoke-Api -Method PUT -Path '/system/user' -Headers $script:sess.platform.AuthHeader -Body @{ userId = [int]$script:ctx.userId; nickname = $nickWant; deptId = [int]$script:ctx.deptSub }
    $d = Invoke-Api -Method GET -Path ("/system/user/" + $script:ctx.userId) -Headers $script:sess.platform.AuthHeader
    $nick = [string](Get-Prop $d.Data 'nickname')
    Assert-True -Condition ($r.Status -eq 200 -and $nick -eq $nickWant) -Expected 'HTTP 200 + nickname 已更新' -Actual ("HTTP {0} nickname={1}" -f $r.Status, $nick) -Detail 'AC-F23-1'
}

Test-Case -Id 'CR-18' -Title '编辑角色名称' -Action {
    $roleWant = "QA-Ops-Edit-$suffix"
    $r = Invoke-Api -Method PUT -Path '/system/role' -Headers $script:sess.platform.AuthHeader -Body @{ roleId = [int]$script:ctx.roleId; roleName = $roleWant; roleKey = $roleKey; roleSort = 5 }
    $d = Invoke-Api -Method GET -Path ("/system/role/" + $script:ctx.roleId) -Headers $script:sess.platform.AuthHeader
    $name = [string](Get-Prop $d.Data 'roleName')
    Assert-True -Condition ($r.Status -eq 200 -and $name -eq $roleWant) -Expected 'HTTP 200 + roleName 已更新' -Actual ("HTTP {0} roleName={1}" -f $r.Status, $name) -Detail 'F-31'
}

Test-Case -Id 'CR-19' -Title '编辑部门名称（ancestors 不变）' -Action {
    $r = Invoke-Api -Method PUT -Path '/system/dept' -Headers $script:sess.platform.AuthHeader -Body @{ deptId = [int]$script:ctx.deptSub; parentId = [int]$script:ctx.deptRoot; deptName = "QA-Dev-Edit-$suffix"; orderNum = 1; status = '0' }
    $d = Invoke-Api -Method GET -Path ("/system/dept/" + $script:ctx.deptSub) -Headers $script:sess.platform.AuthHeader
    $anc = [string](Get-Prop $d.Data 'ancestors')
    $expect = "0,$($script:ctx.deptRoot)"
    Assert-True -Condition ($r.Status -eq 200 -and $anc -eq $expect) -Expected "HTTP 200 + ancestors 仍为 $expect" -Actual ("HTTP {0} ancestors={1}" -f $r.Status, $anc) -Detail 'AC-11-4（祖先链重算）'
}

if ($NewPassword) {
    Test-Case -Id 'CR-20' -Title '重置用户密码（旧密码失效、新密码可用）' -Action {
        $r = Invoke-Api -Method PUT -Path ("/system/user/" + $script:ctx.userId + "/password") -Headers $script:sess.platform.AuthHeader -Body @{ password = $NewPassword }
        $old = Invoke-Api -Method POST -Path '/auth/login' -Body @{ tenantCode = $tenantCode; username = $userName; password = $InitPassword }
        $new = Invoke-Api -Method POST -Path '/auth/login' -Body @{ tenantCode = $tenantCode; username = $userName; password = $NewPassword }
        if ($new.Status -eq 200) { Invoke-Api -Method POST -Path '/auth/logout' -Headers @{ Authorization = "Session $(Get-Prop $new.Data 'sessionId')" } | Out-Null }
        $ok = ($r.Status -eq 200) -and ($old.Status -eq 400) -and ([string]$old.Code -eq 'A0233') -and ($new.Status -eq 200)
        Assert-True -Condition $ok -Expected '重置 200 + 旧密码 400 A0233 + 新密码 200' -Actual ("重置 HTTP {0}；旧 {1} {2}；新 {3}" -f $r.Status, $old.Status, $old.Code, $new.Status) -Detail 'AC-16-1 / AC-16-2'
    }
} else {
    Skip-Case -Id 'CR-20' -Title '重置用户密码' -Reason '未提供 -NewPassword'
}

# ---------- 8. 停用 → 删除（自清理主链路） ---------------------------------
Test-Case -Id 'CR-21' -Title '停用用户后无法登录（401 A0236）' -Action {
    $r = Invoke-Api -Method PUT -Path '/system/user/status' -Headers $script:sess.platform.AuthHeader -Body @{ userId = [int]$script:ctx.userId; status = '1' }
    $login = Invoke-Api -Method POST -Path '/auth/login' -Body @{ tenantCode = $tenantCode; username = $userName; password = $(if ($NewPassword) { $NewPassword } else { $InitPassword }) }
    $ok = ($r.Status -eq 200) -and ($login.Status -eq 401) -and ([string]$login.Code -eq 'A0236')
    Assert-True -Condition $ok -Expected '停用 200 + 登录 401 A0236' -Actual ("停用 HTTP {0}；登录 HTTP {1} {2}" -f $r.Status, $login.Status, $login.Code) -Detail 'AC-15-3'
}

Test-Case -Id 'CR-22' -Title '删除已停用用户' -Action {
    $r = Invoke-Api -Method DELETE -Path ("/system/user/" + $script:ctx.userId) -Headers $script:sess.platform.AuthHeader
    $d = Invoke-Api -Method GET -Path ("/system/user/" + $script:ctx.userId) -Headers $script:sess.platform.AuthHeader
    if ($r.Status -eq 200) { $script:ctx.userDeleted = $true }
    $ok = ($r.Status -eq 200) -and ($d.Status -eq 404)
    Assert-True -Condition $ok -Expected '删除 200 + 详情 404 A0203' -Actual ("删除 HTTP {0}；详情 HTTP {1} {2}" -f $r.Status, $d.Status, $d.Code) -Detail 'AC-F27-1'
}

Test-Case -Id 'CR-23' -Title '删除部门（先子后父）' -Action {
    $r1 = Invoke-Api -Method DELETE -Path ("/system/dept/" + $script:ctx.deptSub) -Headers $script:sess.platform.AuthHeader
    $r2 = Invoke-Api -Method DELETE -Path ("/system/dept/" + $script:ctx.deptRoot) -Headers $script:sess.platform.AuthHeader
    $ok = ($r1.Status -eq 200) -and ($r2.Status -eq 200)
    Assert-True -Condition $ok -Expected '两次删除均 200' -Actual ("子部门 HTTP {0} {1}；根部门 HTTP {2} {3}" -f $r1.Status, $r1.Code, $r2.Status, $r2.Code) -Detail 'AC-12-1'
}

Test-Case -Id 'CR-24' -Title '停用并删除租户（结束链路）' -Action {
    Invoke-Api -Method POST -Path '/auth/tenant/switch/exit' -Headers $script:sess.platform.AuthHeader | Out-Null
    $s1 = Invoke-Api -Method PUT -Path '/system/tenant/status' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = [int]$script:ctx.tenantId; status = '1' }
    # 停用后登录：本租户用户已在 CR-22 删除，故这里只能验证"登录被拒"；
    # 用不存在账号时按登录校验顺序（用户查询先于租户状态）应返回 400 A0233，
    # `403 A0303` 的验证由 SEC-70（用真实账号 b_admin）负责，避免此处误判
    $login = Invoke-Api -Method POST -Path '/auth/login' -Body @{ tenantCode = $tenantCode; username = 'nobody'; password = $InitPassword }
    $s2 = Invoke-Api -Method DELETE -Path ("/system/tenant/" + $script:ctx.tenantId) -Headers $script:sess.platform.AuthHeader
    if ($s2.Status -eq 200) { $script:ctx.tenantDeleted = $true }
    $loginBlocked = (($login.Status -eq 400 -and [string]$login.Code -eq 'A0233') -or ($login.Status -eq 403 -and [string]$login.Code -eq 'A0303'))
    $ok = ($s1.Status -eq 200) -and ($s2.Status -eq 200) -and $loginBlocked
    Assert-True -Condition $ok -Expected '停用 200 + 停用后登录被拒（不存在账号→400 A0233；真实账号 A0303 见 SEC-70）+ 删除 200' -Actual ("停用 {0} {1}；登录 {2} {3}；删除 {4} {5}" -f $s1.Status, $s1.Code, $login.Status, $login.Code, $s2.Status, $s2.Code) -Detail 'AC-03-1 / AC-04-1；AC-28-3 由 SEC-70 覆盖'
}

# ---------- 9. 清理兜底（失败也不影响汇总，但会打印告警） ------------------
Write-Host "--- 清理 ---" -ForegroundColor Cyan
if ($KeepData) {
    Write-Host "已指定 -KeepData：保留租户 $tenantCode（tenantId=$($script:ctx.tenantId)）供人工检查。" -ForegroundColor Yellow
} else {
    if (-not $script:ctx.tenantDeleted -and $script:ctx.tenantId) {
        Write-Host "主链路未删除租户，执行兜底清理…" -ForegroundColor Yellow
        try {
            Invoke-Api -Method POST -Path '/auth/tenant/switch/exit' -Headers $script:sess.platform.AuthHeader | Out-Null
            if (-not $script:ctx.userDeleted -and $script:ctx.userId) {
                Invoke-Api -Method PUT -Path '/system/user/status' -Headers $script:sess.platform.AuthHeader -Body @{ userId = [int]$script:ctx.userId; status = '1' } | Out-Null
                Invoke-Api -Method DELETE -Path ("/system/user/" + $script:ctx.userId) -Headers $script:sess.platform.AuthHeader | Out-Null
            }
            Invoke-Api -Method PUT -Path '/system/tenant/status' -Headers $script:sess.platform.AuthHeader -Body @{ tenantId = [int]$script:ctx.tenantId; status = '1' } | Out-Null
            $del = Invoke-Api -Method DELETE -Path ("/system/tenant/" + $script:ctx.tenantId) -Headers $script:sess.platform.AuthHeader
            Write-Host ("     兜底删除租户结果：HTTP {0} {1}" -f $del.Status, $del.Code)
        } catch {
            Write-Host ("     兜底清理异常（不影响用例结论）：" + $_.Exception.Message) -ForegroundColor Yellow
        }
    }
}
Disconnect-Mtrbac -Session $script:sess.tenantUser
Disconnect-Mtrbac -Session $script:sess.platform

$exitCode = Write-TestSummary -RunName 'run-crud'
exit $exitCode
