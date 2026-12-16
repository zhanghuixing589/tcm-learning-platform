$ErrorActionPreference='Stop'
& (Join-Path $PSScriptRoot '../../ai-service/.venv/Scripts/python.exe') -m unittest discover -s $PSScriptRoot -p test_qa_probe_cli.py
if($LASTEXITCODE -ne 0){throw 'QA probe CLI policy checks failed'}
