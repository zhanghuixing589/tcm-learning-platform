# No Pester dependency; uses only isolated Git fixtures and fake runner commands.
$ErrorActionPreference = 'Stop'
$scriptsRoot = Split-Path -Parent $PSScriptRoot
. (Join-Path $scriptsRoot 'Test-Policy.ps1')
. (Join-Path $scriptsRoot 'Invoke-TestPlan.ps1')
$script:assertions = 0
function Assert([bool]$Condition, [string]$Message) {
    if (!$Condition) { throw "Assertion failed: $Message" }
    $script:assertions++
}
function Invoke-FixtureGit([string[]]$Arguments) { & git @Arguments 2>&1 | Out-Null; if ($LASTEXITCODE -ne 0) { throw "Fixture git failed: $Arguments" } }
$plan = Get-ChangedTestPlan @('docs/modules/knowledge.md','README.md','.agents/skills/project-context/SKILL.md')
$reportChain = New-TestPlan -Modules @('source') -Layers @('backend')
Assert (@('CommunityReportIntegrationTest','CommunityReportMigrationTest','CommunityReportConcurrencyTest' | Where-Object { $_ -notin $reportChain.backend }).Count -eq 0) 'shared consumers retain G1 privacy, migration and concurrency coverage'
Assert (@('CommunityDecisionIntegrationTest','CommunityDecisionConcurrencyTest','CommunityGovernanceMigrationTest','GovernanceNotificationIntegrationTest','GovernanceTimePolicyTest' | Where-Object { $_ -notin $reportChain.backend }).Count -eq 0) 'shared publication consumers retain G2 visibility, workflow, migration, notification and timing coverage'
Assert (@('CommunityRiskEvaluatorTest','CommunityRiskMigrationTest','CommunityRiskPolicyIntegrationTest','CommunityRiskSubmissionIntegrationTest','CommunityRiskReviewIntegrationTest','CommunityRiskConcurrencyTest' | Where-Object { $_ -notin $reportChain.backend }).Count -eq 0) 'shared consumers retain G3 policy, candidate privacy, migration and atomic review coverage'
Assert (@('CommunityCircleIntegrationTest','CommunityCircleMigrationTest' | Where-Object { $_ -notin $reportChain.backend }).Count -eq 0) 'shared consumers retain G4 circle permissions, observation and migration coverage'
Assert ($plan.backend.Count -eq 0 -and $plan.frontend.Count -eq 0 -and $plan.ai.Count -eq 0) 'docs do not launch business tests'
$auditPlan = Get-ChangedTestPlan @('scripts/role_permission_audit.py','scripts/tests/test_role_permission_audit.py')
$cutoverPlan = Get-ChangedTestPlan @('scripts/role_permission_cutover.py','scripts/tests/test_role_permission_cutover.py')
Assert ($cutoverPlan.permissionAudit -and $cutoverPlan.workflow) 'cutover tool selects its real unit checks'
Assert ($auditPlan.permissionAudit -and $auditPlan.workflow) 'read-only permission audit selects its actual unit suite'
Assert ($auditPlan.backend.Count -eq 0 -and $auditPlan.frontend.Count -eq 0 -and $auditPlan.ai.Count -eq 0) 'read-only audit unit checks do not start business services'
$inventoryPlan = Get-ChangedTestPlan @('scripts/generate_p6_verification.py','scripts/tests/test_role_permission_verification.py')
Assert ($inventoryPlan.permissionAudit -and $inventoryPlan.workflow -and $inventoryPlan.backend.Count -eq 0) 'sanitized pending inventory selects its real unit checks without business writes'
$plan = Get-ChangedTestPlan @('backend/src/main/java/cn/tcm/platform/knowledge/application/KnowledgeService.java')
Assert ($plan.backend -contains 'PersonalCenterIntegrationTest' -and $plan.backend -contains 'SourceWorkflowIntegrationTest') 'shared-resource consumers expanded'
Assert ($plan.backend -contains 'SourceReadingIntegrationTest' -and $plan.backend -contains 'KnowledgeProposalIntegrationTest' -and $plan.backend -contains 'SourceProcessingIntegrationTest') 'immutable reading, independent proposals and lease processing stay in shared regression cluster'
Assert ($plan.frontend -contains 'src/modules/account' -and $plan.ai.Count -gt 0) 'cross-layer consumers included'
  Assert ($plan.backend -contains 'KnowledgeTaxonomyIntegrationTest' -and $plan.backend -contains 'KnowledgeTaxonomyMigrationTest') 'typed taxonomy and compatibility migration stay in the shared regression cluster'
Assert ($plan.backend -contains 'ProfessionalAuthorizationIntegrationTest') 'professional scopes remain in the shared source and knowledge regression cluster'
foreach ($path in @('backend/src/main/java/cn/tcm/platform/common/PublishedKnowledge.java','backend/src/main/java/cn/tcm/platform/identity/infrastructure/SecurityConfiguration.java','backend/src/main/resources/db/migration/V7__example.sql','contracts/README.md','.env.example','deploy/nginx.conf','scripts/dev.ps1','unknown/new.bin','backend/pom.xml')) {
    $plan = Get-ChangedTestPlan @($path)
    Assert ($plan.backend -contains '*' -and $plan.frontend -contains '*' -and $plan.ai.Count -gt 0) "conservative fallback: $path"
}
$plan = Get-ChangedTestPlan @('frontend/src/shared/api/client.ts','frontend/package-lock.json')
Assert ($plan.frontend -contains '*' -and $plan.buildFrontend) 'frontend common/lock includes tests and type/build'
Assert ($plan.backend -contains '*') 'client session/auth changes also exercise server security boundaries'
$plan = Get-ChangedTestPlan @('ai-service/app/documents.py')
Assert ($plan.ai.Count -gt 0 -and $plan.backend -contains '*') 'Python contract consumers'
$plan = Get-ChangedTestPlan @('backend/src/test/java/cn/tcm/platform/source/NewSecurityTest.java')
Assert ($plan.backend -contains '*') 'new nested tests cannot fall outside the fixed existing-class cluster'
$plan = Get-ChangedTestPlan @('scripts/test-module.ps1')
Assert ($plan.workflow -and $plan.backend.Count -eq 0) 'workflow self checks only'
foreach ($path in @('scripts/dev.ps1','scripts/Dev-Ports.ps1','scripts/Import-DevEnvironment.ps1')) {
    $plan=Get-ChangedTestPlan @($path)
    Assert ($plan.workflow -and $plan.backend -contains '*' -and $plan.frontend -contains '*' -and $plan.ai.Count -gt 0) 'shared environment retains full regression and port checks'
}
$channel = Get-ChangedTestPlan @('frontend/src/modules/messaging/realtime.ts')
Assert ($channel.backend -contains '*' -and $channel.buildFrontend -and $channel.ai.Count -gt 0) 'message sync verifies session and backend boundaries'
$messages = Get-ChangedTestPlan @('backend/src/main/java/cn/tcm/platform/messaging/domain/ConversationPair.java')
Assert ($messages.backend -contains '*' -and $messages.buildFrontend -and $messages.ai.Count -gt 0) 'messaging changes retain cross-layer coverage'
Assert ((New-TestPlan @('messaging')).backend -contains '*') 'messaging supports direct module selection'
$plan = New-TestPlan @('community')
Assert ($plan.missingCoverage.Count -eq 0 -and $plan.backend -contains '*' -and $plan.frontend -contains '*' -and $plan.ai.Count -gt 0) 'implemented community retains full-layer safety coverage'
$plan = New-TestPlan @('learning')
Assert ($plan.backend -contains 'ReadingQuizIntegrationTest' -and $plan.frontend -contains 'src/modules/learning') 'reading quiz coverage'
$realBooks = Get-ChangedTestPlan @('scripts/test-real-books.ps1')
Assert ($realBooks.backend -contains 'SourceReadingIntegrationTest' -and $realBooks.frontend -contains 'src/modules/knowledge' -and $realBooks.ai -contains 'tests') 'isolated real EPUB acceptance'
$books = Get-ChangedTestPlan @('frontend/e2e/book-import-live.cjs')
Assert ($books.backend -contains 'SourceReadingIntegrationTest' -and $books.backend -contains 'ScienceResourceIntegrationTest' -and $books.frontend -contains 'src/modules/knowledge' -and $books.ai -contains 'tests') 'book import browser dependencies'
$livePhotos = Get-ChangedTestPlan @('frontend/e2e/herb-images-live.cjs')
Assert ($livePhotos.backend -contains 'KnowledgeWorkflowIntegrationTest' -and $livePhotos.frontend -contains 'src/modules/knowledge' -and ($livePhotos.reasons -join ' ') -match 'HerbImageBrowserTest') 'live herb photo browser dependencies'
$photos = Get-ChangedTestPlan @('frontend/e2e/herb-images.spec.ts')
Assert ($photos.backend -contains 'KnowledgeWorkflowIntegrationTest' -and $photos.frontend -contains 'src/modules/knowledge' -and $photos.frontend -contains 'src/modules/account') 'herb photo browser dependencies'
$imports = Get-ChangedTestPlan @('frontend/e2e/knowledge-import-live.cjs')
Assert ($imports.backend -contains 'KnowledgeWorkflowIntegrationTest' -and $imports.backend -contains 'KnowledgeImportMigrationTest' -and $imports.backend -contains 'FormulaCompositionTest' -and $imports.frontend -contains 'src/modules/knowledge') 'structured import browser dependencies'
$plan = New-TestPlan @('recommendation')
Assert ($plan.missingCoverage.Count -eq 0 -and $plan.backend -contains 'HomeRecommendationIntegrationTest' -and $plan.frontend -contains 'src/modules/account') 'home recommendation and community consumers'
$oldLiveSetting=$env:TCM_HOME_LEARNING_BROWSER
try {
    $env:TCM_HOME_LEARNING_BROWSER='1'
    $livePlan=New-TestPlan @('learning','recommendation')
    Assert ($livePlan.backend -contains 'HomeLearningBrowserTest') 'opt-in home and learning live browser coverage'
} finally { $env:TCM_HOME_LEARNING_BROWSER=$oldLiveSetting }
$plan = New-TestPlan @('account')
Assert ($plan.backend -contains 'DirectMessageIntegrationTest' -and $plan.backend -contains 'MessagingMigrationTest' -and $plan.frontend -contains 'src/modules/messaging' -and $plan.frontend -contains 'src/app/PortalLayout.test.ts') 'shared interaction producers retain messaging and notification consumers'
Assert ($plan.backend -contains 'CommunityWorkflowIntegrationTest' -and $plan.backend -contains 'CommunityArticleIntegrationTest' -and $plan.backend -contains 'CommunityConcurrencyTest' -and $plan.backend -contains 'CommunityWriteGuardIntegrationTest') 'personal resource capabilities retain indirect community permission consumers'
$plan = Get-ChangedTestPlan @('backend/src/main/java/cn/tcm/platform/science/application/ScienceReader.java')
Assert ($plan.modules -contains 'science' -and $plan.backend -contains 'SourceReadingIntegrationTest' -and $plan.backend -contains 'ScienceResourceIntegrationTest' -and $plan.backend -contains 'ScienceMigrationTest') 'science shares source products and migration regression'
Assert ($plan.ai -contains 'tests' -and $plan.frontend -contains 'src/modules/knowledge') 'science retains parser and reader consumers'
Assert ($plan.backend -contains 'P6MigrationVerificationTest') 'shared role and reading paths retain isolated P6 migration rehearsal'
Assert ($plan.backend -contains 'CommunityTopicIntegrationTest') 'legacy ARTICLE transition retains topic snapshot consumers'
$layerPlan = Get-ChangedTestPlan @('backend/src/main/java/cn/tcm/platform/science/domain/ScienceRiskRules.java','backend/src/main/java/cn/tcm/platform/source/infrastructure/SourceParser.java')
Assert ($layerPlan.modules -contains 'science' -and $layerPlan.modules -contains 'source' -and $layerPlan.backend -contains 'ScienceRiskRulesTest' -and $layerPlan.backend -contains 'SourceArchiveTest' -and $layerPlan.backend -contains 'SourceProcessingIntegrationTest') 'layered modules retain extracted domain and lease safety coverage'
foreach ($test in @('ScienceReviewIntegrationTest','SciencePublicationIntegrationTest','ScienceSafetyIntegrationTest','ScienceConcurrencyIntegrationTest','ScienceNotificationRollbackIntegrationTest')) {
    Assert ($plan.backend -contains $test) "science workflow safety coverage: $test"
}
$plan = Get-ChangedTestPlan @('backend/src/main/resources/db/migration/V21__science_reading_foundation.sql')
Assert ($plan.backend -contains '*' -and $plan.frontend -contains '*') 'science schema remains a conservative global boundary'
$failed=$false
try { New-TestPlan @('typo') | Out-Null } catch { $failed=$true }
Assert $failed 'unknown module rejected'

$fixture=Join-Path (Split-Path -Parent $scriptsRoot) ('runtime/workflow-fixture-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $fixture -Force | Out-Null
Push-Location $fixture
try {
    Invoke-FixtureGit @('init','-q')
    foreach ($file in @('stage.txt','delete.txt','rename old 中文.txt')) { Set-Content -LiteralPath $file -Value 'initial' }
    Invoke-FixtureGit @('add','--','.')
    Invoke-FixtureGit @('-c','user.name=Workflow Test','-c','user.email=workflow@example.invalid','commit','-qm','fixture base')
    $base=(& git rev-parse HEAD)
    Assert (@(Get-GitChangedPaths).Count -eq 0) 'clean worktree'
    Set-Content stage.txt 'staged'
    Invoke-FixtureGit @('add','--','stage.txt')
    Set-Content stage.txt 'initial' # net worktree matches HEAD, index still changed
    Remove-Item -LiteralPath (Join-Path $fixture 'delete.txt') # one explicitly known fixture file
    Invoke-FixtureGit @('mv','--','rename old 中文.txt','rename new 中文.txt')
    Set-Content -LiteralPath 'untracked space 中文.txt' -Value 'new'
    $paths=@(Get-GitChangedPaths)
    foreach ($expected in @('stage.txt','delete.txt','rename old 中文.txt','rename new 中文.txt','untracked space 中文.txt')) {
        Assert ($paths -contains $expected) "Git detects $expected"
    }
    Invoke-FixtureGit @('add','--','.')
    Invoke-FixtureGit @('-c','user.name=Workflow Test','-c','user.email=workflow@example.invalid','commit','-qm','fixture change')
    Assert (@(Get-GitChangedPaths -Base $base) -contains 'rename old 中文.txt') 'base includes committed deletion side of rename'
    $failed=$false
    try { Get-GitChangedPaths -Base 'nonexistent-workflow-ref' | Out-Null } catch { $failed=$true }
    Assert $failed 'invalid base fails closed'
} finally { Pop-Location }

function Invoke-WorkflowFailure { $global:LASTEXITCODE=23; Write-Output 'expected fixture failure' }
function Invoke-WorkflowSuccess { $global:LASTEXITCODE=0; Write-Output 'expected fixture success' }
$plan=New-TestPlan @('source') @('ai')
$plan.reasons=@('Self-test fixture only: fake commands are not business test evidence.')
$fixtureResults=Join-Path $fixture 'runner-results'
$json=Invoke-TestPlan -Plan $plan -PlanOnly
Assert (($json | ConvertFrom-Json).ai -contains 'tests') 'preview returns JSON without executing'
$failed=$false
try { Invoke-TestPlan -Plan $plan -Python 'Invoke-WorkflowFailure' -EvidenceRoot $fixtureResults } catch { $failed=$true }
Assert $failed 'runner propagates nonzero native exit'
Invoke-TestPlan -Plan $plan -Python 'Invoke-WorkflowSuccess' -EvidenceRoot $fixtureResults
$results=@(Get-ChildItem -LiteralPath $fixtureResults -Filter result.json -Recurse | ForEach-Object { Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json })
Assert (@($results | Where-Object status -eq 'failed').Count -eq 1) 'failed result persisted'
Assert (@($results | Where-Object status -eq 'selected-checks-passed').Count -eq 1) 'success result persisted'
. (Join-Path $scriptsRoot 'Dev-Ports.ps1')
Assert (!(Test-DevServiceProcesses -Services @())) 'missing service records cannot be reused'
$staleServices=@('backend','frontend','ai') | ForEach-Object { @{service=$_;id=$PID;startedTicks='1'} }
Assert (!(Test-DevServiceProcesses -Services $staleServices)) 'a reused live PID with a different start time cannot be reused'
Assert ([bool](Get-Process -Id $PID)) 'stale-record validation never stops the unrelated live process'
$portFixture=Join-Path $fixture 'ports'
New-Item -ItemType Directory -Path (Join-Path $portFixture 'runtime') -Force | Out-Null
$startupLock=Enter-DevStartLock -ProjectRoot $portFixture
try {
    $failed=$false
    try { $unexpectedLock=Enter-DevStartLock -ProjectRoot $portFixture; $unexpectedLock.Dispose() } catch { $failed=$true }
    Assert $failed 'concurrent launch in the same worktree is rejected'
} finally { $startupLock.Dispose() }
$startupLock=Enter-DevStartLock -ProjectRoot $portFixture
$startupLock.Dispose()
Assert $true 'startup lock releases after launcher ends'
$ports=Get-DevPorts -ProjectRoot $portFixture
Assert ($ports.FrontendPort -eq 5177 -and $ports.BackendPort -eq 8084 -and $ports.AiPort -eq 8004) 'stable main defaults'
Set-Content -LiteralPath (Join-Path $portFixture '.git') -Value 'gitdir: fixture'
$failed=$false
try { Get-DevPorts -ProjectRoot $portFixture } catch { $failed=$true }
Assert $failed 'linked worktree cannot silently reuse main ports'
$ports=Get-DevPorts -ProjectRoot $portFixture -Overrides @{FrontendPort=15178;BackendPort=18085;AiPort=18005}
Assert ($ports.BackendPort -eq 18085) 'explicit complete worktree ports supported'
$profilePath=Join-Path $portFixture 'runtime/dev-ports.json'
@{FrontendPort=15178;BackendPort=18085;AiPort=18005} | ConvertTo-Json | Set-Content $profilePath
$ports=Get-DevPorts -ProjectRoot $portFixture -Overrides @{AiPort=18006}
Assert ($ports.FrontendPort -eq 15178 -and $ports.AiPort -eq 18006) 'local profile and explicit override precedence'
foreach ($badProfile in @(@{FrontendPort=5177;BackendPort=5177;AiPort=8004},@{FrontendPort=70000;BackendPort=8084;AiPort=8004},@{FrontendPort=5177},@{FrontendPort=5177.5;BackendPort=8084;AiPort=8004})) {
    $badProfile | ConvertTo-Json | Set-Content $profilePath
    $failed=$false
    try { Get-DevPorts -ProjectRoot $portFixture } catch { $failed=$true }
    Assert $failed 'invalid/incomplete/duplicate port profiles fail closed'
}
$busyListener=[System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback,0)
try {
    $busyListener.Start()
    $busyPort=$busyListener.LocalEndpoint.Port
    $failed=$false
    try { Assert-DevPortAvailable -Port $busyPort -Service 'fixture' } catch { $failed=$_.Exception.Message -like "*fixture*127.0.0.1:$busyPort*" }
    Assert $failed 'busy port reports service and endpoint'
} finally { $busyListener.Stop() }
Assert-DevPortAvailable -Port $busyPort -Service 'fixture'
Assert $true 'released port is available'
$environmentFixture=Join-Path $fixture 'environment'
New-Item -ItemType Directory -Path (Join-Path $environmentFixture 'scripts'),(Join-Path $environmentFixture 'runtime') -Force | Out-Null
foreach ($file in @('Dev-Ports.ps1','Import-DevEnvironment.ps1')) { Copy-Item -LiteralPath (Join-Path $scriptsRoot $file) -Destination (Join-Path $environmentFixture "scripts/$file") }
@{port=12345;password='fixture-only'} | ConvertTo-Json | Set-Content (Join-Path $environmentFixture 'runtime/dev-mysql.json')
@{jwt='fixture-only';internal='fixture-only'} | ConvertTo-Json | Set-Content (Join-Path $environmentFixture 'runtime/dev-secrets.json')
@('AI_EMBEDDING_PROVIDER_CODE=fixture-provider','AI_FACT_TEMPLATE_VERSION=fixture-facts','AI_INTERNAL_TOKEN=must-not-import') | Set-Content (Join-Path $environmentFixture 'runtime/qa.env')
$env:AI_EMBEDDING_PROVIDER_CODE='process-provider'
[Environment]::SetEnvironmentVariable('AI_FACT_TEMPLATE_VERSION',$null,'Process')
$env:SERVER_ADDRESS='::'
& {
    . (Join-Path $environmentFixture 'scripts/Import-DevEnvironment.ps1') -BackendPort 18085 -FrontendPort 15178 -AiPort 18005
    Assert ($env:SERVER_ADDRESS -eq '127.0.0.1' -and $env:SERVER_PORT -eq '18085') 'environment pins IPv4 loopback and selected backend'
    Assert ($env:BACKEND_URL -eq 'http://127.0.0.1:18085' -and $env:AI_BACKEND_URL -eq $env:BACKEND_URL) 'frontend proxy and AI callback use same backend'
    Assert ($env:AI_BASE_URL -eq 'http://127.0.0.1:18005' -and $env:ALLOWED_ORIGINS -eq 'http://localhost:15178,http://127.0.0.1:15178') 'AI endpoint and allowed origins follow selected profile'
    Assert ($env:AI_EMBEDDING_PROVIDER_CODE -eq 'process-provider' -and $env:AI_FACT_TEMPLATE_VERSION -eq 'fixture-facts') 'Q1 config imports keep process precedence and allow fixed fact-template version'
    Assert ($env:AI_INTERNAL_TOKEN -ne 'must-not-import') 'QA model file cannot replace application identity'
}
$qaPlan=Get-ChangedTestPlan @('scripts/qa_isolation.py','scripts/probe-qa.ps1')
Assert ($qaPlan.qaTools -and $qaPlan.workflow -and $qaPlan.backend -contains '*') 'QA tooling retains safety regressions and actual tool tests'
$qaPlan=New-TestPlan @('qa')
 $pipelinePlan=Get-ChangedTestPlan @('scripts/run_q1_pipeline.py')
 Assert ($pipelinePlan.qaTools -and $pipelinePlan.workflow -and $pipelinePlan.backend -contains '*') 'isolated pipeline runner selects shared regression'
 $vectorPlan=Get-ChangedTestPlan @('scripts/run_q1_vector_acceptance.py')
 Assert ($vectorPlan.qaTools -and $vectorPlan.workflow -and $vectorPlan.backend -contains '*') 'isolated vector acceptance runner retains conservative shared coverage'
Assert ($qaPlan.missingCoverage.Count -eq 0 -and $qaPlan.backend -contains '*' -and $qaPlan.frontend -contains '*' -and $qaPlan.ai -contains 'tests') 'Q4 keeps all layers and has dedicated suites'
$sharedQa=New-TestPlan @('knowledge')
Assert ($sharedQa.backend -contains 'RagEligibilityIntegrationTest') 'shared evidence changes select strict RAG gate'
Assert ($sharedQa.backend -contains 'IndexDispatchIntegrationTest') 'shared job tables select Q1 outbox transaction and fencing regressions'
foreach ($suite in @('IndexSnapshotIntegrationTest','IndexPublicationIntegrationTest','IndexInvalidationIntegrationTest','IndexLegacyJobsIntegrationTest','IndexJobLeaseIntegrationTest','IndexCommitIntegrationTest','IndexRealPipelineIntegrationTest','IndexGenerationIntegrationTest','FormulaRecognitionIntegrationTest','RetrievalIntegrationTest','QaSessionsIntegrationTest','QaGenerationIntegrationTest','QaHttpIntegrationTest','IndexSummaryCacheIntegrationTest','IndexRedisConnectionsIntegrationTest','IndexJobsAdminIntegrationTest','IndexInternalApiIntegrationTest','IndexStreamsIntegrationTest','IndexSchedulerTest')) { Assert ($sharedQa.backend -contains $suite) "shared publication and rights changes select $suite" }
$redisPlan=Get-ChangedTestPlan @('scripts/dev_redis.py','scripts/tests/test_qa_redis_infrastructure.py')
Assert ($redisPlan.qaTools -and $redisPlan.workflow -and $redisPlan.backend -contains '*') 'Redis infrastructure changes execute tool and shared regressions'
@('INDEX_REDIS_CACHE_ENABLED=true','INDEX_REDIS_CACHE_PASSWORD=fixture-redis-only','INDEX_REDIS_CACHE_PROBE_PASSWORD=must-not-import','DB_PASSWORD=must-not-import') | Set-Content (Join-Path $environmentFixture 'runtime/index-redis.env')
$env:INDEX_REDIS_CACHE_ENABLED='false'
[Environment]::SetEnvironmentVariable('INDEX_REDIS_CACHE_PASSWORD',$null,'Process')
[Environment]::SetEnvironmentVariable('INDEX_REDIS_CACHE_PROBE_PASSWORD',$null,'Process')
. (Join-Path $environmentFixture 'scripts/Import-DevEnvironment.ps1') -BackendPort 18085 -FrontendPort 15178 -AiPort 18005
Assert ($env:INDEX_REDIS_CACHE_ENABLED -eq 'false' -and $env:INDEX_REDIS_CACHE_PASSWORD -eq 'fixture-redis-only') 'Redis process values win and allowed application credential imports'
Assert (-not $env:INDEX_REDIS_CACHE_PROBE_PASSWORD -and $env:DB_PASSWORD -eq 'fixture-only') 'Redis probe and datasource credentials cannot enter application via Redis file'
$dispatchPlan=Get-ChangedTestPlan @('scripts/run_q1_dispatch_acceptance.py')
Assert ($dispatchPlan.qaTools -and $dispatchPlan.workflow -and $dispatchPlan.backend -contains '*') 'Q1 real transport runner keeps tools and shared regressions'
$migrationPlan=Get-ChangedTestPlan @('scripts/run_q1_migration_acceptance.py')
Assert ($migrationPlan.qaTools -and $migrationPlan.workflow -and $migrationPlan.backend -contains '*') 'private Linux migration fallback keeps safety coverage'
@('INDEX_JOBS_ENABLED=true','INDEX_CONFIG_HASH=ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff','INDEX_RELAY_DELAY_MS=1500','INDEX_REDIS_STREAMS_PROBE_PASSWORD=must-not-import') | Set-Content (Join-Path $environmentFixture 'runtime/index-redis.env')
$env:INDEX_JOBS_ENABLED='false'
[Environment]::SetEnvironmentVariable('INDEX_CONFIG_HASH',$null,'Process')
[Environment]::SetEnvironmentVariable('INDEX_RELAY_DELAY_MS',$null,'Process')
. (Join-Path $environmentFixture 'scripts/Import-DevEnvironment.ps1') -BackendPort 18085 -FrontendPort 15178 -AiPort 18005
Assert ($env:INDEX_JOBS_ENABLED -eq 'false') 'relay process switch cannot be overwritten by local file'
Assert ($env:INDEX_CONFIG_HASH -eq ('f'*64) -and $env:INDEX_RELAY_DELAY_MS -eq '1500' -and -not $env:INDEX_REDIS_STREAMS_PROBE_PASSWORD) 'relay hash and delay import without probe credentials'
Write-Host "Workflow checks passed: $script:assertions assertions. Fixtures: $fixture"

