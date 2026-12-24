#Requires -Version 7.2
# Run on the trusted signing workstation after reviewing main.
param([Parameter(Mandatory)][string]$Notes,[switch]$SignOnly)
$ErrorActionPreference='Stop'
$here=Split-Path -Parent $PSScriptRoot
$head=git -C $here rev-parse HEAD
if($LASTEXITCODE -ne 0){throw 'Missing local checkout'}
$gradle=Get-Content "$here/app/build.gradle.kts" -Raw
if($gradle -notmatch 'versionName\s*=\s*"([0-9.]+)"'){throw 'No versionName'}
$version=$Matches[1]
if($gradle -notmatch 'versionCode\s*=\s*(\d+)'){throw 'No versionCode'}
$code=[int]$Matches[1]
$env:GIT_TERMINAL_PROMPT='0'
$env:GCM_INTERACTIVE='Never'
$credentials="protocol=https`nhost=github.com`n`n" | git credential fill 2>$null
$token=($credentials -match '^password=') -replace '^password=',''
if(!$token){throw 'GitHub login required'}
$headers=@{Authorization="Bearer $token";'User-Agent'='Yitong-release';Accept='application/vnd.github+json'}
$repo='https://api.github.com/repos/XIHE2024/ruanjianchuangxin'
if((Invoke-RestMethod "$repo/commits/main" -Headers $headers).sha -ne $head){throw 'Checkout must match main'}
$runs=(Invoke-RestMethod "$repo/actions/workflows/yitong.yml/runs?branch=main&status=success&head_sha=$head" -Headers $headers).workflow_runs
$run=$runs | Where-Object { $_.head_repository.full_name -eq 'XIHE2024/ruanjianchuangxin' -and $_.event -in @('push','workflow_dispatch') } | Select-Object -First 1
if(!$run){throw 'Wait for the Yitong build of this commit to succeed'}
$asset=(Invoke-RestMethod "$repo/actions/runs/$($run.id)/artifacts" -Headers $headers).artifacts |
    Where-Object { $_.name -eq 'yitong-unsigned' -and !$_.expired } | Select-Object -First 1
if(!$asset){throw 'Build artifact expired. Run the build again.'}
$target=Join-Path ([IO.Path]::GetTempPath()) ('Yitong-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $target|Out-Null
$url="$repo/actions/artifacts/$($asset.id)/zip"
# Only the GitHub API receives the login token. Download the redirected archive in
# bounded segments so a slow transfer does not require restarting the whole file.
$redirect=Invoke-WebRequest $url -Headers $headers -MaximumRedirection 0 -SkipHttpErrorCheck -ErrorAction SilentlyContinue
$link=[Uri]$redirect.Headers['Location'][0]
if(!$link -or $link.Scheme -ne 'https'){throw 'Missing secure GitHub artifact redirect'}
$length=[long]$asset.size_in_bytes
if($length -lt 1 -or $length -gt 160MB){throw 'Unexpected artifact size'}
$parts=[int][Math]::Ceiling($length/1MB)
$done=0..($parts-1) | ForEach-Object -ThrottleLimit 10 -Parallel {
    $part=$_
    $start=$part*1MB
    $end=[Math]::Min([long]($using:length-1),[long]($start+1MB-1))
    $file=Join-Path $using:target "part-$part"
    for($attempt=0;$attempt -lt 3;$attempt++){
        try{
            $r=Invoke-WebRequest -Uri $using:link -Headers @{Range="bytes=$start-$end"} -OutFile $file -PassThru -TimeoutSec 120 -ErrorAction Stop
            if($r.StatusCode -eq 206 -and (Get-Item $file).Length -eq ($end-$start+1)){return $part}
        }catch{Start-Sleep -Seconds 2}
    }
}
if(@($done).Count -ne $parts){throw 'Could not retrieve all archive segments'}
$archive=[IO.File]::Create("$target/build.zip")
try {
    foreach($part in 0..($parts-1)){
        $file=Join-Path $target "part-$part"
        $inputFile=[IO.File]::OpenRead($file)
        try{$inputFile.CopyTo($archive)}finally{$inputFile.Dispose()}
        Remove-Item -LiteralPath $file
    }
}finally{$archive.Dispose()}
if($asset.digest -ne "sha256:$((Get-FileHash "$target/build.zip").Hash)"){throw 'Build digest mismatch'}
Expand-Archive -LiteralPath "$target/build.zip" -DestinationPath $target
$unsigned="$target/app-release-unsigned.apk"
$signed="$target/Yitong-$version.apk"
$ksdir="$env:USERPROFILE\.android\YitongRelease"
$tools=Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools\35.0.1'
if(!(Test-Path "$tools/lib/apksigner.jar")){$tools=Join-Path $here '../../../DayLensLab/sdk/build-tools/35.0.1'}
$jar="$tools/lib/apksigner.jar"
$secret=Get-Content "$ksdir/signing.dpapi" | ConvertTo-SecureString
try {
    $env:YT_SIGN=([Net.NetworkCredential]::new("",$secret)).Password
    & "$env:JAVA_HOME/bin/java.exe" -jar $jar sign --ks "$ksdir/yitong-1.p12" --ks-key-alias yitong --ks-pass env:YT_SIGN --v4-signing-enabled false --out $signed $unsigned
    if($LASTEXITCODE -ne 0){throw 'Signing failed'}
}finally{
    Remove-Item Env:YT_SIGN -ErrorAction SilentlyContinue
    $secret.Dispose()
}
& "$env:JAVA_HOME/bin/java.exe" -jar $jar verify -v $signed
if($LASTEXITCODE -ne 0){throw 'Verification failed'}
Write-Output "Signed package: $signed"
if($SignOnly){return}
& "$PSScriptRoot/Publish.ps1" -Kind app -Version $version -Code $code -File $signed -Notes $Notes
