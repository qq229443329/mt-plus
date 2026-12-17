# =============================================================================
# run-ui-f55-63.ps1 — seed v1.2（63 节点）UI F55 子集复跑：API TC-128 + CDP 六页
# 用法（PS 5.1+）：
#   powershell -NoProfile -ExecutionPolicy Bypass -File run-utf8.ps1 -Script run-ui-f55-63.ps1
# =============================================================================
#requires -Version 5.1

param(
    [string]$BaseUrl = 'http://127.0.0.1:8090/api',
    [string]$UiBase = 'http://127.0.0.1:5173',
    [string]$TenantAUser = 'a_admin',
    [string]$TenantAPassword = 'Test@1234'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

Initialize-TestRun -BaseUrl $BaseUrl -RunName 'ui-f55-63'

Test-Case -Id 'UI-01' -Title 'TC-128 GET /system/menu/tree 节点数=63（tenantA）' -Action {
    $sess = Connect-Mtrbac -TenantCode 'tenantA' -Username $TenantAUser -Password $TenantAPassword
  try {
        $r = Invoke-Api -Method GET -Path '/system/menu/tree' -Headers $sess.AuthHeader
        $n = Count-TreeNodes -Nodes $r.Data
        $ok = ($r.Status -eq 200) -and ([string]$r.Code -eq '00000') -and ($n -eq 63)
        return Assert-True -Condition $ok -Expected 'HTTP 200 + nodes=63' -Actual ("HTTP {0} nodes={1}" -f $r.Status, $n) -Detail 'AC-F36-1 / seed v1.2'
    }
  finally {
        Disconnect-Mtrbac $sess
    }
}

$nodeScript = Join-Path $PSScriptRoot 'ui-accept-f55-63.mjs'
if (-not (Test-Path $nodeScript)) {
    Skip-Case -Id 'UI-02' -Title 'AC-F55-1 六页 CDP 冒烟' -Reason 'ui-accept-f55-63.mjs 缺失'
}
else {
    Test-Case -Id 'UI-02' -Title 'AC-F55-1 六页 CDP 冒烟（菜单展开行=63）' -Action {
        $env:UI_BASE = $UiBase
        $out = & node $nodeScript 2>&1 | Out-String
        Write-Host $out
        $pass = ($LASTEXITCODE -eq 0)
        return Assert-True -Condition $pass -Expected 'node exit 0 + menu expanded rows=63' -Actual ("exit={0}" -f $LASTEXITCODE) -Detail ($out.Substring(0, [Math]::Min(500, $out.Length)))
    }
}

$exitCode = Write-TestSummary -RunName 'run-ui-f55-63'
exit $exitCode