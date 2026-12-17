# =============================================================================
# common.ps1 — G4 接口自动化公共库（纯离线，只用 PowerShell 内置能力）
# 项目：mtrbac 多租户 RBAC 通用框架
# 说明：
#   1) 兼容 PowerShell 5.1（Windows 自带）与 7+；5.1 走 try/catch 取错误响应体
#   2) 不安装任何模块；不直连数据库（DB 断言见 sql-asserts.sql）
#   3) 所有脚本通过 `param()` 传凭据，**不硬编码密码**
#   4) 失败不中断：每个用例独立 try/catch，末尾统一打印汇总表
# =============================================================================
#requires -Version 5.1

$ErrorActionPreference = 'Stop'

# PowerShell 7+ 支持 -SkipHttpErrorCheck；5.1 用 try/catch 兼容
$script:Ps7Plus = ($PSVersionTable.PSVersion.Major -ge 7)

# ---- 全局状态 ---------------------------------------------------------------
$script:ApiBase   = 'http://127.0.0.1:8090/api'
$script:Results   = [System.Collections.Generic.List[object]]::new()
$script:ReportDir = $null

# ---- 基础工具 ---------------------------------------------------------------

function Initialize-TestRun {
    param(
        [Parameter(Mandatory)][string]$BaseUrl,
        [string]$RunName = 'mtrbac-api-run',
        [string]$ReportDir
    )
    if ($PSVersionTable.PSVersion.Major -lt 5) {
        throw "需要 PowerShell 5.1 及以上（当前 $($PSVersionTable.PSVersion)）"
    }
    $script:ApiBase = $BaseUrl.TrimEnd('/')
    $script:Results.Clear()
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    if (-not $ReportDir) {
        # 本文件可能被 dot-source 进 scriptblock（PS 5.1 下的 UTF-8 兼容做法），此时
        # $PSScriptRoot 为空，回退到当前工作目录（约定在 automation/ 下执行）。
        $baseDir = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
        $ReportDir = Join-Path $baseDir 'reports'
    }
    if (-not (Test-Path $ReportDir)) { New-Item -ItemType Directory -Path $ReportDir -Force | Out-Null }
    $script:ReportDir = $ReportDir
    $script:RunName = $RunName
    Write-Host ""
    Write-Host "===== $RunName =====" -ForegroundColor Cyan
    Write-Host "BaseUrl  : $script:ApiBase"
    Write-Host "报告目录 : $script:ReportDir"
    Write-Host "PS 版本  : $($PSVersionTable.PSVersion)（HTTP 错误处理模式：$(if ($script:Ps7Plus) { 'SkipHttpErrorCheck' } else { 'try/catch' })）"
    Write-Host "开始时间 : $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
    Write-Host ""
}

function Get-ApiOrigin {
    # /actuator/health 不在 /api 下，需要去掉 /api 后缀
    return ($script:ApiBase -replace '/api/?$', '')
}

function Get-Prop {
    param($Object, [string]$Name)
    if ($null -eq $Object) { return $null }
    $p = $Object.PSObject.Properties[$Name]
    if ($null -eq $p) { return $null }
    return $p.Value
}

function Test-HasProp {
    param($Object, [string]$Name)
    if ($null -eq $Object) { return $false }
    return ($null -ne $Object.PSObject.Properties[$Name])
}

# ---- HTTP 调用 --------------------------------------------------------------

<#
  PS 5.1 的 Invoke-WebRequest 常把 UTF-8 响应体按 ISO-8859-1 解码，导致 JSON 内中文（如 nickname）写入报告乱码。
  将误解码字符串按 Latin-1 取字节后再按 UTF-8 还原（本 API 统一 charset=utf-8）。
#>
function Repair-ApiBodyUtf8 {
    param([string]$Text)
    if (-not $Text) { return $Text }
    $latin = [System.Text.Encoding]::GetEncoding('iso-8859-1')
    $bytes = $latin.GetBytes($Text)
    return [System.Text.Encoding]::UTF8.GetString($bytes)
}

function Invoke-Api {
    param(
        [Parameter(Mandatory)][ValidateSet('GET', 'POST', 'PUT', 'DELETE', 'OPTIONS')][string]$Method,
        [Parameter(Mandatory)][string]$Path,
        [hashtable]$Headers,
        $Body,
        [int]$TimeoutSec = 30
    )
    $uri = if ($Path -match '^https?://') { $Path } else { "$($script:ApiBase)$Path" }
    $h = @{ 'Accept' = 'application/json' }
    if ($Headers) { foreach ($k in $Headers.Keys) { $h[$k] = $Headers[$k] } }

    $req = @{ Method = $Method; Uri = $uri; Headers = $h; TimeoutSec = $TimeoutSec }
    if (-not $script:Ps7Plus) { $req['UseBasicParsing'] = $true }
    if ($null -ne $Body) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Depth 10 -Compress }
        $req['Body'] = [System.Text.Encoding]::UTF8.GetBytes($json)
        $req['ContentType'] = 'application/json; charset=utf-8'
    }

    $status = 0
    $content = ''
    $hdrTrace = $null

    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    if ($script:Ps7Plus) {
        $resp = Invoke-WebRequest @req -SkipHttpErrorCheck
        $status = [int]$resp.StatusCode
        $content = [string]$resp.Content
        if ($resp.Headers.ContainsKey('X-Trace-Id')) { $hdrTrace = $resp.Headers['X-Trace-Id'] }
    } else {
        # Windows PowerShell 5.1：4xx/5xx 会抛异常，从异常里取状态码与响应体
        try {
            $resp = Invoke-WebRequest @req
            $status = [int]$resp.StatusCode
            $content = Repair-ApiBodyUtf8 -Text ([string]$resp.Content)
            if ($resp.Headers.ContainsKey('X-Trace-Id')) { $hdrTrace = $resp.Headers['X-Trace-Id'] }
        } catch {
            $ex = $_.Exception
            $webResp = $null
            if ($ex.PSObject.Properties['Response']) { $webResp = $ex.Response }
            if ($null -eq $webResp) { $sw.Stop(); throw }
            $status = [int]$webResp.StatusCode
            if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
                $content = Repair-ApiBodyUtf8 -Text ([string]$_.ErrorDetails.Message)
            } else {
                try {
                    $stream = $webResp.GetResponseStream()
                    $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::UTF8)
                    $content = $reader.ReadToEnd()
                    $reader.Dispose()
                } catch { $content = '' }
            }
        }
    }
    $sw.Stop()

    $parsed = $null
    if ($content) {
        try { $parsed = $content | ConvertFrom-Json } catch { $parsed = $null }
    }

    [pscustomobject]@{
        Method      = $Method
        Path        = $Path
        Status      = $status
        Raw         = $content
        Json        = $parsed
        Code        = Get-Prop $parsed 'code'
        Msg         = Get-Prop $parsed 'msg'
        Data        = Get-Prop $parsed 'data'
        TraceId     = Get-Prop $parsed 'traceId'
        HeaderTrace = $hdrTrace
        ElapsedMs   = [int]$sw.ElapsedMilliseconds
    }
}

# ---- 断言 -------------------------------------------------------------------

function New-Assert {
    param(
        [string]$Expected,
        [string]$Actual,
        [bool]$Pass,
        [string]$Detail = ''
    )
    [pscustomobject]@{ Expected = $Expected; Actual = $Actual; Pass = $Pass; Detail = $Detail }
}

function Assert-Api {
    param(
        $Response,
        [int]$Status,
        [string]$Code,
        [string]$Note = '',
        [scriptblock]$Extra
    )
    $exp = "HTTP $Status + code=$Code"
    $act = "HTTP $($Response.Status) + code=$($Response.Code)"
    $pass = ($Response.Status -eq $Status) -and ([string]$Response.Code -eq $Code)
    $detail = $Note
    if (-not $pass) {
        $detail = "$Note；实际 msg=$($Response.Msg)"
    }
    if ($pass -and $Extra) {
        $r = & $Extra $Response
        if ($r -is [bool]) { if (-not $r) { $pass = $false; $detail = "$Note；附加断言失败" } }
        elseif ($r -is [string] -and $r) { $pass = $false; $detail = "$Note；附加断言失败：$r" }
    }
    New-Assert -Expected $exp -Actual $act -Pass $pass -Detail $detail
}

function Assert-True {
    param(
        [bool]$Condition,
        [string]$Expected,
        [string]$Actual,
        [string]$Detail = ''
    )
    New-Assert -Expected $Expected -Actual $Actual -Pass $Condition -Detail $Detail
}

function Assert-FieldSet {
    # 断言响应体字段集合恰为 {code,msg,data,traceId}（P-04：不得出现 success 等多余字段）
    param($Response, [string]$Note = '')
    $names = @()
    if ($Response.Json) { $names = @($Response.Json.PSObject.Properties.Name | Sort-Object) }
    $expected = @('code', 'data', 'msg', 'traceId')
    $pass = (($names -join ',') -eq ($expected -join ','))
    New-Assert -Expected ('字段集合 = ' + ($expected -join ',')) -Actual ('字段集合 = ' + ($names -join ',')) -Pass $pass -Detail $Note
}

# ---- 用例执行框架 -----------------------------------------------------------

function Add-Result {
    param([string]$Id, [string]$Title, [string]$Expected, [string]$Actual, [string]$Result, [string]$Detail = '')
    $script:Results.Add([pscustomobject]@{
            Id       = $Id
            Title    = $Title
            Result   = $Result
            Expected = $Expected
            Actual   = $Actual
            Detail   = $Detail
        })
    $color = switch ($Result) { 'PASS' { 'Green' } 'SKIP' { 'Yellow' } default { 'Red' } }
    Write-Host ("[{0}] {1} {2}" -f $Result, $Id, $Title) -ForegroundColor $color
}

function Test-Case {
    # $Action 必须返回 New-Assert/Assert-Api/Assert-True 的对象
    param(
        [Parameter(Mandatory)][string]$Id,
        [Parameter(Mandatory)][string]$Title,
        [Parameter(Mandatory)][scriptblock]$Action
    )
    try {
        $r = & $Action
        if ($null -eq $r) {
            Add-Result -Id $Id -Title $Title -Expected '(未返回断言)' -Actual '(null)' -Result 'FAIL' -Detail 'Action 未返回断言对象'
            return
        }
        $result = if ($r.Pass) { 'PASS' } else { 'FAIL' }
        Add-Result -Id $Id -Title $Title -Expected $r.Expected -Actual $r.Actual -Result $result -Detail $r.Detail
    } catch {
        Add-Result -Id $Id -Title $Title -Expected '(见用例)' -Actual ("EXCEPTION: " + $_.Exception.Message) -Result 'FAIL' -Detail $_.ScriptStackTrace
    }
}

function Skip-Case {
    param([string]$Id, [string]$Title, [string]$Reason)
    Add-Result -Id $Id -Title $Title -Expected '(前置数据缺失)' -Actual '(跳过)' -Result 'SKIP' -Detail $Reason
}

# ---- 认证 -------------------------------------------------------------------

function Get-CaptchaState {
    $r = Invoke-Api -Method GET -Path '/auth/captcha'
    [pscustomobject]@{
        Response = $r
        Enabled  = Get-Prop $r.Data 'enabled'
        Key      = Get-Prop $r.Data 'captchaKey'
        Image    = Get-Prop $r.Data 'captchaImage'
        Expire   = Get-Prop $r.Data 'expireSeconds'
    }
}

function Connect-Mtrbac {
    param(
        [Parameter(Mandatory)][string]$TenantCode,
        [Parameter(Mandatory)][string]$Username,
        [Parameter(Mandatory)][string]$Password,
        [string]$CaptchaKey,
        [string]$CaptchaCode
    )
    $body = @{ tenantCode = $TenantCode; username = $Username; password = $Password }
    if ($CaptchaKey) { $body['captchaKey'] = $CaptchaKey; $body['captchaCode'] = $CaptchaCode }
    $r = Invoke-Api -Method POST -Path '/auth/login' -Body $body
    if ($r.Status -ne 200 -or [string]$r.Code -ne '00000') {
        throw "登录失败：tenantCode=$TenantCode username=$Username → HTTP $($r.Status) code=$($r.Code) msg=$($r.Msg)"
    }
    $sid = Get-Prop $r.Data 'sessionId'
    if (-not $sid) { throw "登录响应缺少 sessionId（契约 §A2）" }
    [pscustomobject]@{
        SessionId  = $sid
        AuthHeader = @{ Authorization = "Session $sid" }
        Data       = $r.Data
        Response   = $r
    }
}

function Disconnect-Mtrbac {
    param($Session)
    if (-not $Session) { return }
    try { Invoke-Api -Method POST -Path '/auth/logout' -Headers $Session.AuthHeader | Out-Null } catch { }
}

# ---- 分页 / 树 工具 ---------------------------------------------------------

function Get-PageItems {
    param($Response)
    $data = $Response.Data
    if ($null -eq $data) { return @() }
    $list = Get-Prop $data 'list'
    if ($null -eq $list) { return @() }
    return @($list)
}

function Find-NodeByPerms {
    # 在菜单树中按 perms 找节点（递归）
    param($Nodes, [string]$Perms)
    foreach ($n in @($Nodes)) {
        if ($null -eq $n) { continue }
        if ([string](Get-Prop $n 'perms') -eq $Perms) { return $n }
        $children = Get-Prop $n 'children'
        if ($children) {
            $hit = Find-NodeByPerms -Nodes $children -Perms $Perms
            if ($null -ne $hit) { return $hit }
        }
    }
    return $null
}

function Count-TreeNodes {
    param($Nodes)
    $count = 0
    foreach ($n in @($Nodes)) {
        if ($null -eq $n) { continue }
        $count++
        $children = Get-Prop $n 'children'
        if ($children) { $count += (Count-TreeNodes -Nodes $children) }
    }
    return $count
}

function Test-TreeHasButtonNode {
    param($Nodes)
    foreach ($n in @($Nodes)) {
        if ($null -eq $n) { continue }
        if ([string](Get-Prop $n 'menuType') -eq 'F') { return $true }
        $children = Get-Prop $n 'children'
        if ($children) { if (Test-TreeHasButtonNode -Nodes $children) { return $true } }
    }
    return $false
}

# ---- 汇总与报告 -------------------------------------------------------------

function Write-TestSummary {
    param([string]$RunName = 'mtrbac-api-run')
    $total = $script:Results.Count
    $pass  = @($script:Results | Where-Object { $_.Result -eq 'PASS' }).Count
    $fail  = @($script:Results | Where-Object { $_.Result -eq 'FAIL' }).Count
    $skip  = @($script:Results | Where-Object { $_.Result -eq 'SKIP' }).Count
    $rate  = if ($total -gt 0) { [math]::Round(($pass / [double]$total) * 100, 1) } else { 0 }

    Write-Host ""
    Write-Host ('=' * 100) -ForegroundColor Cyan
    Write-Host "汇总表：$RunName    时间：$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')" -ForegroundColor Cyan
    Write-Host ('=' * 100) -ForegroundColor Cyan
    $script:Results |
        Select-Object Id, Result, Title, Expected, Actual |
        Format-Table -AutoSize |
        Out-String -Width 220 |
        Write-Host

    Write-Host ("通过 = {0} ／ 失败 = {1} ／ 跳过 = {2} ／ 合计 = {3} ／ 通过率 = {4}%" -f $pass, $fail, $skip, $total, $rate) `
        -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })

    if ($fail -gt 0) {
        Write-Host ""
        Write-Host "失败明细：" -ForegroundColor Red
        $script:Results | Where-Object { $_.Result -eq 'FAIL' } | ForEach-Object {
            Write-Host ("  [{0}] {1}" -f $_.Id, $_.Title) -ForegroundColor Red
            Write-Host ("      期望：{0}" -f $_.Expected)
            Write-Host ("      实际：{0}" -f $_.Actual)
            if ($_.Detail) { Write-Host ("      备注：{0}" -f $_.Detail) }
        }
    }
    if ($skip -gt 0) {
        Write-Host ""
        Write-Host "跳过明细（前置数据缺失，不计入失败，但必须在报告中补齐）：" -ForegroundColor Yellow
        $script:Results | Where-Object { $_.Result -eq 'SKIP' } | ForEach-Object {
            Write-Host ("  [{0}] {1} — {2}" -f $_.Id, $_.Title, $_.Detail) -ForegroundColor Yellow
        }
    }

    if ($script:ReportDir) {
        $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
        $csv = Join-Path $script:ReportDir ("{0}-{1}.csv" -f $RunName, $stamp)
        $json = Join-Path $script:ReportDir ("{0}-{1}.json" -f $RunName, $stamp)
        $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
        $csvText = ($script:Results | ConvertTo-Csv -NoTypeInformation) -join "`r`n"
        [System.IO.File]::WriteAllText($csv, $csvText, $utf8NoBom)
        $payload = [pscustomobject]@{
            runName  = $RunName
            time     = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
            baseUrl  = $script:ApiBase
            total    = $total; pass = $pass; fail = $fail; skip = $skip; passRate = $rate
            results  = $script:Results
        } | ConvertTo-Json -Depth 6
        [System.IO.File]::WriteAllText($json, $payload, $utf8NoBom)
        Write-Host ""
        Write-Host "报告已保存（UTF-8 无 BOM）："
        Write-Host "  CSV  : $csv"
        Write-Host "  JSON : $json"
    }

    return $(if ($fail -eq 0) { 0 } else { 1 })
}
