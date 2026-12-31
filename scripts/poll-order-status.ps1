param(
    [Parameter(Mandatory = $true)][long]$OrderId,
    [string]$Token = 'demo-token-1',
    [string]$BaseUrl = 'http://127.0.0.1:8081',
    [int]$Attempts = 20,
    [int]$IntervalSeconds = 1
)

$headers = @{ authorization = $Token }
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)

for ($i = 1; $i -le $Attempts; $i++) {
    try {
        $webResponse = Invoke-WebRequest -Uri "$BaseUrl/flash-order/$OrderId/status" `
            -Headers $headers -UseBasicParsing -TimeoutSec 10
        # Windows PowerShell 5.1 may decode JSON as ISO-8859-1; decode the raw UTF-8 body explicitly.
        $json = [System.Text.Encoding]::UTF8.GetString($webResponse.RawContentStream.ToArray())
        $response = $json | ConvertFrom-Json
        if (-not $response.success) {
            Write-Host "[$i/$Attempts] 查询失败: $($response.errorMsg)"
            break
        }

        $data = $response.data
        Write-Host ("[{0}/{1}] orderId={2} status={3} message={4}" -f $i, $Attempts, $data.orderId, $data.status, $data.message)
        if ($data.status -eq 'SUCCESS' -or $data.status -eq 'FAILED' -or $data.status -eq 'CANCELLED') {
            break
        }
    } catch {
        Write-Host "[$i/$Attempts] HTTP/网络错误: $($_.Exception.Message)"
    }

    Start-Sleep -Seconds $IntervalSeconds
}

