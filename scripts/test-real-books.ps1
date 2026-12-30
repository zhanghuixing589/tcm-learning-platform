[CmdletBinding()]
param([Parameter(Mandatory=$true)][string]$BookDirectory)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$directory=(Resolve-Path -LiteralPath $BookDirectory).Path
$books=@(Get-ChildItem -LiteralPath $directory -File -Recurse -Filter '*.epub')
$expected=@('本草纲目','黄帝内经','脉经','伤寒论')
if ($books.Count -ne 4 -or (Compare-Object $expected $books.BaseName)) {throw 'Expected the four K5 EPUB books'}
if (!(Test-Path -LiteralPath "$root/frontend/dist/index.html")) {throw 'Build frontend first'}
$name='k5-private-'+[guid]::NewGuid().ToString('N')
$envNames=@('MINIO_ROOT_USER','MINIO_ROOT_PASSWORD','TCM_K5_REAL_DIR','TCM_K5_ENDPOINT','TCM_K5_SECRET','TCM_BOOK_BROWSER')
$prior=@{}
foreach($key in $envNames){$prior[$key]=[Environment]::GetEnvironmentVariable($key)}
$started=$false
try {
    $env:MINIO_ROOT_USER='k5-local'
    $env:MINIO_ROOT_PASSWORD=[guid]::NewGuid().ToString('N')
    $container=docker run --pull=never --rm -d --name $name --tmpfs /data:rw,size=512m -p 127.0.0.1::9000 -e MINIO_ROOT_USER -e MINIO_ROOT_PASSWORD minio/minio:latest server /data
    if($LASTEXITCODE -ne 0){throw 'Failed to start private MinIO'}
    $started=$true
    $binding=docker port $name 9000/tcp
    if($binding -notmatch '^127\.0\.0\.1:\d+$'){throw 'Expected a loopback-only port'}
    $env:TCM_K5_ENDPOINT="http://$binding"
    $env:TCM_K5_SECRET=$env:MINIO_ROOT_PASSWORD
    $env:MINIO_ROOT_PASSWORD=$null
    $env:MINIO_ROOT_USER=$null
    $env:TCM_K5_REAL_DIR=$directory
    $env:TCM_BOOK_BROWSER='1'
    & (Join-Path $PSScriptRoot 'test-qa-isolated.ps1') -TestPattern 'BookImportBrowserTest'
    if($LASTEXITCODE -ne 0){throw 'Book verification failed'}
} finally {
    foreach($key in $envNames){[Environment]::SetEnvironmentVariable($key,$prior[$key])}
    if($started){
        docker rm -f $name | Out-Null
        if($LASTEXITCODE -ne 0){throw "Check temporary container $name"}
        Write-Output 'K5_PRIVATE_STORE_REMOVED'
    }
}
