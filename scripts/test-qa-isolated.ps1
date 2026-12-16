[CmdletBinding(DefaultParameterSetName='Pattern')]
param(
    [Parameter(Mandatory=$true,ParameterSetName='Pattern')][string]$TestPattern,
    [Parameter(Mandatory=$true,ParameterSetName='Changed')][switch]$Changed,
    [string]$Python
)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$arguments=@((Join-Path $PSScriptRoot 'qa_isolation.py'),'--shell',(Get-Process -Id $PID).Path)
if ($Changed) { $arguments += '--changed' } else { $arguments += @('--test-pattern',$TestPattern) }
if($Python){$arguments+=@('--python',$Python)}
& (Join-Path $root 'ai-service/.venv/Scripts/python.exe') @arguments
exit $LASTEXITCODE
