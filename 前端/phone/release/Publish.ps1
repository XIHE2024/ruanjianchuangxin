#Requires -Version 7.2
param(
    [Parameter(Mandatory)][ValidateSet('app','model')] [string] $Kind,
    [Parameter(Mandatory)][string] $File,
    [Parameter(Mandatory)][ValidatePattern('^[0-9]+\.[0-9]+\.[0-9]+$')][string] $Version,
    [Parameter(Mandatory)][ValidateRange(1,2147483647)][int] $Code,
    [Parameter(Mandatory)][string] $Notes,
    [switch] $DraftOnly
)
$ErrorActionPreference = 'Stop'
$path = (Resolve-Path -LiteralPath $File).Path
$tag = "yitong-$Kind-v$Version"
$name = if($Kind -eq 'app'){"Yitong-$Version.apk"}else{"Yitong-Qwen3-$Version.gguf"}
$size = (Get-Item -LiteralPath $path).Length
$hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $path).Hash.ToLowerInvariant()
if($Kind -eq 'app'){
    if($size -gt 160MB -or !$path.EndsWith('.apk')){throw 'Expected the small APK, not the offline bundle'}
} else {
    $stream = [IO.File]::OpenRead($path)
    try { $magic = [byte[]]::new(4); $null=$stream.Read($magic,0,4) } finally { $stream.Dispose() }
    if([Text.Encoding]::ASCII.GetString($magic) -ne 'GGUF' -or $size -gt 1GB){throw 'Expected the compatible GGUF file'}
}
if($Notes.Length -gt 600){throw 'Release notes exceed 600 characters'}
$dir = "$env:USERPROFILE\.android\YitongRelease"
$pw = Get-Content -LiteralPath "$dir\signing.dpapi" | ConvertTo-SecureString
$cert = [Security.Cryptography.X509Certificates.X509Certificate2]::new("$dir\yitong-1.p12",$pw,[Security.Cryptography.X509Certificates.X509KeyStorageFlags]::EphemeralKeySet)
try {
    if($cert.GetCertHashString('SHA256') -ne 'C54D9CA52ABA9E6D5BCEBF492EADDFD64DC63608B1FA60C7FC35EB4FE1CA495F'){throw 'Signing identity mismatch'}
    $key = [Security.Cryptography.X509Certificates.RSACertificateExtensions]::GetRSAPrivateKey($cert)
    $payload=[ordered]@{package='com.xihe.yitong';kind=$Kind;version=$Version;code=$Code;name=$name;tag=$tag;size=$size;sha256=$hash;notes=$Notes;engine=1}
    $bytes=[Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Compress))
    $signature=$key.SignData($bytes,[Security.Cryptography.HashAlgorithmName]::SHA256,[Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $marker='<!-- yitong1 '+[Convert]::ToBase64String($bytes)+' '+[Convert]::ToBase64String($signature)+' -->'
} finally { if($key){$key.Dispose()};$cert.Dispose();$pw.Dispose() }
$env:GIT_TERMINAL_PROMPT='0'
$env:GCM_INTERACTIVE='Never'
$credentials="protocol=https`nhost=github.com`n`n" | git credential fill 2>$null
$token=($credentials -match '^password=') -replace '^password=',''
if(!$token){throw 'GitHub login required'}
$headers=@{Authorization="Bearer $token";'User-Agent'='Yitong-release';Accept='application/vnd.github+json'}
$repo='https://api.github.com/repos/XIHE2024/ruanjianchuangxin'
function Invoke-ProjectApi([string]$route,[string]$method='GET',$data=$null){
    $opt=@{Headers=$headers;Uri=$repo+$route;Method=$method;TimeoutSec=45}
    if($null -ne $data){
        $opt.Body=[Text.Encoding]::UTF8.GetBytes(($data|ConvertTo-Json -Depth 8 -Compress))
        $opt.ContentType='application/json'
    }
    Invoke-RestMethod @opt
}
$head=(Invoke-ProjectApi '/commits/main').sha
if(!$DraftOnly -and $Kind -eq 'app' -and $head -ne (git -C $PSScriptRoot rev-parse HEAD)){ throw 'Push the release commit to main first' }
$existing=Invoke-ProjectApi '/releases?per_page=100' | ForEach-Object {$_} | Where-Object tag_name -eq $tag
if($existing -and !$existing.draft){throw 'Version already published. Increment it.'}
$extra=if($Kind -eq 'app'){'保留原应用，直接覆盖安装。首次安装可在设置中单独下载 Qwen。'}else{'Qwen3-0.6B Q4_K_M by Unsloth · Apache-2.0 · https://huggingface.co/unsloth/Qwen3-0.6B-GGUF · https://www.apache.org/licenses/LICENSE-2.0'}
$title=if($Kind -eq 'app'){"忆瞳 v$Version"}else{"忆瞳 · Qwen3 模型 v$Version"}
$data=@{tag_name=$tag;name=$title;target_commitish=$head;body="$Notes`n`n$extra`n`nSHA-256  $hash`n`n$marker";draft=$true}
if($existing){
    if(!$existing.body.Contains($marker)){throw 'Existing draft differs. Check it in GitHub.'}
    $draft=Invoke-ProjectApi "/releases/$($existing.id)" PATCH $data
}else{ $draft=Invoke-ProjectApi '/releases' POST $data }
Write-Output "Draft id $($draft.id)"
$asset=$draft.assets | Where-Object name -eq $name
if(!$asset){
    $url="https://uploads.github.com/repos/XIHE2024/ruanjianchuangxin/releases/$($draft.id)/assets?name=$name"
    $asset=Invoke-RestMethod -Uri $url -Method Post -Headers $headers -InFile $path -ContentType 'application/octet-stream' -TimeoutSec 1500
}
if($asset.size -ne $size -or $asset.state -ne 'uploaded' -or ($asset.digest -and $asset.digest -ne "sha256:$hash")){throw 'Uploaded asset verification failed'}
Write-Output "Uploaded and checked $name"
if(!$DraftOnly){
    Invoke-ProjectApi '/actions/workflows/yitong.yml/dispatches' POST @{ref='main';inputs=@{draft=[string]$draft.id}}
    Write-Output 'Validation and publication requested. Check the Yitong workflow in Actions.'
}
