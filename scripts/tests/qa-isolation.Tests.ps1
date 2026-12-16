$ErrorActionPreference='Stop'
& (Join-Path $PSScriptRoot '../../ai-service/.venv/Scripts/python.exe') -m unittest discover -s (Join-Path $PSScriptRoot '.') -p test_qa_isolation.py
if ($LASTEXITCODE -ne 0) { throw 'QA isolation policy checks failed' }
