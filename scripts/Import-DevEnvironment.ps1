param([int]$BackendPort,[int]$FrontendPort,[int]$AiPort)
$ErrorActionPreference='Stop'
$projectRoot=Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'Dev-Ports.ps1')
$environmentPortOverrides=@{}
foreach ($name in @('BackendPort','FrontendPort','AiPort')) {
    if ($PSBoundParameters.ContainsKey($name)) { $environmentPortOverrides[$name]=$PSBoundParameters[$name] }
}
$environmentPorts=Get-DevPorts -ProjectRoot $projectRoot -Overrides $environmentPortOverrides
$BackendPort=$environmentPorts.BackendPort; $FrontendPort=$environmentPorts.FrontendPort; $AiPort=$environmentPorts.AiPort
$statePath=Join-Path $projectRoot 'runtime\dev-mysql.json'
if (!(Test-Path -LiteralPath $statePath)) { throw 'Run python scripts/dev_mysql.py start first' }
$state=Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
$secretPath=Join-Path $projectRoot 'runtime\dev-secrets.json'
if (!(Test-Path -LiteralPath $secretPath)) {
    @{jwt=([guid]::NewGuid().ToString()+[guid]::NewGuid().ToString());internal=([guid]::NewGuid().ToString()+[guid]::NewGuid().ToString())} | ConvertTo-Json | Set-Content -LiteralPath $secretPath -Encoding UTF8
}
$secrets=Get-Content -LiteralPath $secretPath -Raw | ConvertFrom-Json
$env:DB_URL="jdbc:mysql://127.0.0.1:$($state.port)/tcm_stage_one?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8"
$env:DB_USERNAME='tcm_stage'; $env:DB_PASSWORD=$state.password
$env:JWT_SECRET=$secrets.jwt; $env:AI_INTERNAL_TOKEN=$secrets.internal
$env:COOKIE_SECURE='false'; $env:SERVER_PORT="$BackendPort"
$env:SERVER_ADDRESS='127.0.0.1'
$env:ALLOWED_ORIGINS="http://localhost:$FrontendPort,http://127.0.0.1:$FrontendPort"
$env:AI_BASE_URL="http://127.0.0.1:$AiPort"; $env:BACKEND_URL="http://127.0.0.1:$BackendPort"
$env:AI_BACKEND_URL="http://127.0.0.1:$BackendPort"
$env:AVATAR_STORAGE_DIR=Join-Path $projectRoot 'runtime\avatars'
$env:SOURCE_STORAGE_DIR=Join-Path $projectRoot 'runtime\source-files'
# Import only the restricted application identity; root credentials never enter Java.
$minioEnvPath=Join-Path $projectRoot 'runtime\minio.env'
if (Test-Path -LiteralPath $minioEnvPath) {
    foreach ($minioLine in [System.IO.File]::ReadAllLines($minioEnvPath)) {
        if ($minioLine -match '^(TCM_MINIO_APP_ACCESS_KEY|TCM_MINIO_APP_SECRET_KEY)=(.+)$') {
            [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')
        }
    }
}
$env:TCM_MINIO_ENDPOINT='http://127.0.0.1:19000'
$env:TCM_MINIO_BUCKET='tcm-learning-sources'

# Optional QA settings: process values win, and auth/system variables are never imported here.
$qaKeys=@('AI_MODEL_BASE_URL','AI_MODEL_API_KEY','AI_MODEL_NAME','AI_EMBEDDING_BASE_URL','AI_EMBEDDING_API_KEY','AI_EMBEDDING_MODEL','AI_EMBEDDING_DIMENSIONS','AI_EMBEDDING_DISTANCE','AI_EMBEDDING_PROVIDER_CODE','AI_FACT_TEMPLATE_VERSION','AI_CHROMA_HOST','AI_CHROMA_PORT','AI_CHROMA_SSL','AI_CHROMA_TENANT','AI_CHROMA_DATABASE','AI_CHROMA_TOKEN','AI_NEO4J_URI','AI_NEO4J_USER','AI_NEO4J_PASSWORD','AI_NEO4J_DATABASE','AI_INDEX_GENERATION','AI_CHUNK_VERSION','AI_GRAPH_PROJECTION_VERSION','AI_PROBE_TIMEOUT_SECONDS','AI_PROBE_TTL_SECONDS')
$qaPath=Join-Path $projectRoot 'runtime/qa.env'
if(Test-Path -LiteralPath $qaPath){
    foreach($line in [System.IO.File]::ReadAllLines($qaPath)){
        if($line -match '^([A-Z0-9_]+)=(.*)$' -and $Matches[1] -in $qaKeys){
            if(-not [Environment]::GetEnvironmentVariable($Matches[1],'Process')){
                [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')
            }
        }
    }
}

# Redis application credentials only. Probe/admin secrets never enter Java.
$indexRedisKeys=@('INDEX_JOBS_ENABLED','INDEX_CONFIG_HASH','INDEX_RELAY_DELAY_MS','AI_INDEX_NAMESPACE','INDEX_REDIS_CACHE_ENABLED','INDEX_REDIS_STREAMS_ENABLED','INDEX_REDIS_CACHE_HOST','INDEX_REDIS_CACHE_PORT','INDEX_REDIS_CACHE_USERNAME','INDEX_REDIS_CACHE_PASSWORD','INDEX_REDIS_CACHE_SSL','INDEX_REDIS_STREAMS_HOST','INDEX_REDIS_STREAMS_PORT','INDEX_REDIS_STREAMS_USERNAME','INDEX_REDIS_STREAMS_PASSWORD','INDEX_REDIS_STREAMS_SSL')
$indexRedisPath=Join-Path $projectRoot 'runtime/index-redis.env'
if(Test-Path -LiteralPath $indexRedisPath){
    foreach($line in [System.IO.File]::ReadAllLines($indexRedisPath)){
        if($line -match '^([A-Z0-9_]+)=(.*)$' -and $Matches[1] -in $indexRedisKeys){
            if(-not [Environment]::GetEnvironmentVariable($Matches[1],'Process')){
                [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')
            }
        }
    }
}
