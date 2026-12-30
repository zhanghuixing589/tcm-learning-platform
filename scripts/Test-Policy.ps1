# Single source of test selection; no services are started while computing plans.
Set-StrictMode -Version Latest
function New-TestPlan {
    param([string[]]$Modules, [string[]]$Layers = @('backend','frontend','ai'))
    $known = @('all','identity','account','source','science','content','knowledge','operations','messaging','common','community','qa','learning','recommendation')
    foreach ($item in $Modules) { if ($item -notin $known) { throw "Unknown module: $item" } }
    foreach ($item in $Layers) { if ($item -notin @('backend','frontend','ai')) { throw "Unknown layer: $item" } }
    # Community has implemented suites; keep its conservative full-layer boundary.
    # G1/G2 have dedicated governance suites; deferred G4-G6 retain their acceptance plans.
    $global = @($Modules | Where-Object { $_ -in @('all','common','identity','operations','messaging','community','qa') }).Count -gt 0
    $chain = @($Modules | Where-Object { $_ -in @('account','source','science','content','knowledge','learning','recommendation') }).Count -gt 0
    # Layer moves stay inside their business module; include extracted domain rules.
    # Shared SQL resources, publication validity, evidence, review and personal lists
    # form one regression cluster even without Java imports between all callers.
    $backend = @(); $front = @(); $ai = @()
    if ('backend' -in $Layers) {
        if ($global) { $backend = @('*') }
        elseif ($chain) { $backend = @('IdentityIntegrationTest','PersonalCenterIntegrationTest','CommunityWorkflowIntegrationTest','CommunityArticleIntegrationTest','CommunityWriteGuardIntegrationTest','CommunityConcurrencyTest','SourceWorkflowIntegrationTest','SourceReadingIntegrationTest','SourceProcessingIntegrationTest','ScienceResourceIntegrationTest','ScienceReviewIntegrationTest','SciencePublicationIntegrationTest','ScienceNotificationRollbackIntegrationTest','ScienceSafetyIntegrationTest','ScienceConcurrencyIntegrationTest','ScienceReaderTest','ScienceMigrationTest','SourceParserBundleTest','SourceObjectStoreTest','SourceStorageMigrationTest','SourceFileMetadataTest','SourceValidationV2Test','EpubValidationTest','HomeRecommendationIntegrationTest','ReadingQuizIntegrationTest','KnowledgeWorkflowIntegrationTest','FormulaCompositionTest','KnowledgeImportMigrationTest','KnowledgeProposalIntegrationTest','ProfessionalAuthorizationIntegrationTest','KnowledgeTaxonomyIntegrationTest','KnowledgeTaxonomyMigrationTest') }
    }
    if ($chain -and 'backend' -in $Layers -and $backend -notcontains '*') { $backend += @('ScienceRiskRulesTest','SourceArchiveTest','P6MigrationVerificationTest','CommunityTopicIntegrationTest','CommunityReportIntegrationTest','CommunityReportMigrationTest','CommunityReportConcurrencyTest','CommunityDecisionIntegrationTest','CommunityDecisionConcurrencyTest','CommunityGovernanceMigrationTest','GovernanceNotificationIntegrationTest','DirectMessageIntegrationTest','MessagingMigrationTest','GovernanceTimePolicyTest','CommunityRiskEvaluatorTest','CommunityRiskMigrationTest','CommunityRiskPolicyIntegrationTest','CommunityRiskSubmissionIntegrationTest','CommunityRiskReviewIntegrationTest','CommunityRiskConcurrencyTest','CommunityCircleIntegrationTest','CommunityCircleMigrationTest') }
    if ($chain -and 'backend' -in $Layers -and $backend -notcontains '*') { $backend += @('RagEligibilityIntegrationTest','IndexDispatchIntegrationTest','IndexSnapshotIntegrationTest','IndexPublicationIntegrationTest','IndexInvalidationIntegrationTest','IndexLegacyJobsIntegrationTest','IndexJobLeaseIntegrationTest','IndexCommitIntegrationTest','IndexRealPipelineIntegrationTest','IndexGenerationIntegrationTest','FormulaRecognitionIntegrationTest','RetrievalIntegrationTest','QaSessionsIntegrationTest','QaGenerationIntegrationTest','QaHttpIntegrationTest','IndexSummaryCacheIntegrationTest','IndexRedisConnectionsIntegrationTest','IndexJobsAdminIntegrationTest','IndexInternalApiIntegrationTest','IndexStreamsIntegrationTest','IndexSchedulerTest') }
    if ('frontend' -in $Layers) {
        if ($global) { $front = @('*') }
        elseif ($chain) { $front = @('src/modules/search','src/modules/community','src/modules/account','src/modules/messaging','src/app/PortalLayout.test.ts','src/modules/learning','src/modules/knowledge','src/modules/qa','src/shared/api/client.test.ts','src/router/access.test.ts') }
    }
    if ('ai' -in $Layers -and ($global -or @($Modules | Where-Object { $_ -in @('source','science','content','knowledge','qa') }).Count -gt 0)) { $ai = @('tests') }
    if ($chain -and 'backend' -in $Layers -and $env:TCM_HOME_LEARNING_BROWSER -eq '1' -and $backend -notcontains '*') {
        $backend += 'HomeLearningBrowserTest'
    }
    [pscustomobject][ordered]@{
        modules = @($Modules | Sort-Object -Unique); layers = @($Layers | Sort-Object -Unique)
        backend = $backend; frontend = $front; ai = $ai; buildFrontend = ($front.Count -gt 0)
        workflow = $false; permissionAudit = $false; qaTools = $false; paths = @(); reasons = @('Selected layers are explicit; inspect consumers before narrowing. Shared-resource modules expand as one regression cluster.')
        manual = @('Review changed behavior and consumers. For auth/session, routing, upload or publication changes run affected real-browser scenarios; record any unverified coverage.')
        missingCoverage = @()
    }
}

function Get-ChangedTestPlan {
    param([string[]]$Paths)
    $modules = @(); $layers = @(); $reasons = @(); $workflow = $false; $permissionAudit = $false; $qaTools = $false
    foreach ($raw in $Paths) {
        $path = $raw.Replace('\','/')
        if ($path -match '^contracts/') { $modules += 'all'; $layers += @('backend','frontend','ai'); $reasons += "Contract: $path" }
        elseif ($path -match '^scripts/(qa_isolation|probe_qa|dev_redis|run_q1_dispatch_acceptance|run_q1_migration_acceptance|run_q1_vector_acceptance|run_q1_pipeline)\.py$' -or $path -match '^scripts/(test-qa-isolated|probe-qa)\.ps1$' -or $path -match '^scripts/tests/(test_qa_.+\.py|qa-.+\.Tests\.ps1)$') { $workflow = $true; $qaTools = $true; $modules += 'all'; $layers += @('backend','frontend','ai'); $reasons += "QA isolation/probe/infrastructure tool: $path" }
        elseif ($path -in @('scripts/role_permission_cutover.py','scripts/tests/test_role_permission_cutover.py','scripts/role_permission_audit.py','scripts/generate_p6_verification.py','scripts/tests/test_role_permission_audit.py','scripts/tests/test_role_permission_verification.py')) { $workflow = $true; $permissionAudit = $true; $reasons += "Role permission verification/cutover tool: $path" }
        elseif ($path -match '^scripts/(Test-Policy|Invoke-TestPlan|test-module|test-changed|check-env)\.ps1$' -or $path -eq 'scripts/tests/workflow.Tests.ps1') { $workflow = $true }
        elseif ($path -match '^scripts/(dev|Dev-Ports|Import-DevEnvironment)\.ps1$') { $workflow = $true; $modules += 'all'; $layers += @('backend','frontend','ai'); $reasons += "Shared development environment and port wiring: $path" }
        elseif ($path -match '^(AGENTS|MODULE_INDEX|DEVELOPMENT_STATE|DECISIONS|README|PRODUCT|DESIGN|task_plan|findings|progress)\.md$' -or $path -match '^(docs/|\.agents/skills/).+\.md$') { }
        elseif ($path -match '^backend/src/test/') { $modules += 'all'; $layers += 'backend'; $reasons += "Test source changed; include newly added or moved classes: $path" }
        elseif ($path -match '^backend/src/main/java/cn/tcm/platform/([^/]+)/') {
            $module = $Matches[1]
            if ($module -in @('identity','common','operations','messaging')) { $modules += 'all'; $layers += @('backend','frontend','ai') }
            elseif ($module -in @('account','source','science','content','knowledge','community','qa','learning','recommendation')) {
                $modules += $module; $layers += @('backend','frontend')
                if ($module -in @('source','science','content','knowledge','qa')) { $layers += 'ai' }
            } else { $modules += 'all'; $layers += @('backend','frontend','ai') }
        }
        elseif ($path -in @('frontend/e2e/book-import-live.cjs','scripts/test-real-books.ps1')) {
            $modules += @('source','science'); $layers += @('backend','frontend','ai')
            $reasons += "Book sources and independent science drafts: run gated BookImportBrowserTest with isolated QA database"
        }
        elseif ($path -in @('frontend/e2e/herb-images.spec.ts','frontend/e2e/herb-images-live.cjs')) {
            $modules += 'knowledge'; $layers += @('backend','frontend')
            $reasons += "Herb image upload and version access: run herb-images.spec.ts and gated HerbImageBrowserTest with isolated QA database"
        }
        elseif ($path -match '^frontend/e2e/knowledge-import(s\.spec\.ts|-live\.cjs)$') {
            $modules += 'knowledge'; $layers += @('backend','frontend')
            $reasons += "Structured imports: run knowledge-imports.spec.ts and gated KnowledgeImportBrowserTest with isolated QA database"
        }
        elseif ($path -match '^frontend/(src/modules/messaging/|e2e/messaging-|vite\.config\.ts$)') {
            $modules += 'messaging'; $layers += @('backend','frontend','ai')
            $reasons += "Message sync, websocket proxy and session isolation: $path"
        }
        elseif ($path -match '^frontend/src/(shared/(api|stores)/|router/)' -or $path -match '^frontend/src/modules/account/(AuthView\.vue|passwordPolicy\.(ts|test\.ts))$') {
            $modules += 'identity'; $layers += @('backend','frontend'); $reasons += "Client authentication/routing boundary: $path"
        }
        elseif ($path -match '^frontend/src/modules/(account|knowledge|learning|admin)/') {
            $module = $Matches[1]
            if ($module -eq 'admin') { $module = 'identity' }
            $modules += $module; $layers += 'frontend'
        }
        elseif ($path -match '^frontend/') { $modules += 'all'; $layers += 'frontend' }
        elseif ($path -match '^ai-service/') { $modules += 'all'; $layers += @('ai','backend','frontend') }
        else { $modules += 'all'; $layers += @('backend','frontend','ai'); $reasons += "Unmapped/shared configuration or schema: $path" }
    }
    $plan = New-TestPlan -Modules @($modules | Sort-Object -Unique) -Layers @($layers | Sort-Object -Unique)
    $plan.paths = @($Paths | Sort-Object -Unique); $plan.workflow = $workflow; $plan.permissionAudit = $permissionAudit; $plan.qaTools = $qaTools
    $plan.reasons = @($reasons)
    if ($modules.Count -eq 0) { $plan.reasons += 'Documentation/workflow-only change: no business suite selected; validate links, claims and workflow tests.' }
    else { $plan.reasons += 'Expanded by shared tables, publication/evidence rules and consumers; inspect diff for additional dynamic dependencies.' }
    return $plan
}

function Get-GitChangedPaths {
    param([string]$Base)
    $commands = @()
    if ($Base) {
        & git rev-parse --verify "$Base^{commit}" 1>$null 2>$null
        if ($LASTEXITCODE -ne 0) { throw "Invalid Git base: $Base" }
        $mergeBase = & git merge-base HEAD $Base
        if ($LASTEXITCODE -ne 0) { throw 'Cannot determine merge base' }
        $commands += ,@('diff','--name-only','--no-renames','-z',"$mergeBase",'HEAD','--')
    }
    $commands += ,@('diff','--name-only','--no-renames','-z','HEAD','--')
    # Separate cached/unstaged diffs also catch staged edits undone in the worktree.
    $commands += ,@('diff','--cached','--name-only','--no-renames','-z','--')
    $commands += ,@('diff','--name-only','--no-renames','-z','--')
    $commands += ,@('ls-files','--others','--exclude-standard','-z','--')
    $paths = @()
    foreach ($arguments in $commands) {
        $output = @(& git -c core.quotepath=false @arguments)
        if ($LASTEXITCODE -ne 0) { throw 'Git change discovery failed; no test result claimed.' }
        $paths += ($output -join "`n").Split([char]0, [System.StringSplitOptions]::RemoveEmptyEntries)
    }
    @($paths | Sort-Object -Unique)
}
