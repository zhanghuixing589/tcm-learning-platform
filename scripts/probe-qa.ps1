[CmdletBinding()]
param(
 [ValidateSet('ReadOnly','IsolatedSmoke')][string]$Mode='ReadOnly',
 [ValidateSet('embedding','chroma','graph','generation')][string[]]$Components=@('embedding','chroma','graph','generation'),
 [string]$Python=(Join-Path $PSScriptRoot '../ai-service/.venv/Scripts/python.exe')
)
$arguments=@((Join-Path $PSScriptRoot 'probe_qa.py'),'--mode',$(if($Mode -eq 'ReadOnly'){'READ_ONLY'}else{'ISOLATED_SMOKE'}),'--components')+$Components
& $Python @arguments
exit $LASTEXITCODE
