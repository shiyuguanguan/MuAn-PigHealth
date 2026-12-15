param(
    [switch]$final
)

$ErrorActionPreference = 'Stop'

$runnerDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$projectRoot = Resolve-Path (Join-Path $runnerDir '..\..')
$backendJar = Join-Path $projectRoot 'backend\target\backend-1.0.0.jar'
$backendClasses = Join-Path $projectRoot 'backend\target\classes'
$adapterSource = Join-Path $runnerDir 'ExperimentAdapters.java'
$adapterClasses = Join-Path $runnerDir '.classes'
$adapterLib = Join-Path $runnerDir '.lib'
$configPath = Join-Path $projectRoot 'experiment\config\experiment-config.yml'
$pythonRunner = Join-Path $runnerDir 'run_experiment.py'

foreach ($command in @('java', 'javac', 'python', 'mysql')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Required command is missing from PATH: $command"
    }
}

if (-not (Test-Path -LiteralPath $backendJar) -or -not (Test-Path -LiteralPath $backendClasses)) {
    Write-Host 'Backend build output is missing. Running mvn package...'
    Push-Location (Join-Path $projectRoot 'backend')
    try {
        mvn.cmd -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Backend build failed.' }
    } finally {
        Pop-Location
    }
}

New-Item -ItemType Directory -Path $adapterClasses -Force | Out-Null
New-Item -ItemType Directory -Path $adapterLib -Force | Out-Null
Get-ChildItem -LiteralPath $adapterClasses -Filter '*.class' -ErrorAction SilentlyContinue | Remove-Item -Force

$jacksonRoot = Join-Path $env:USERPROFILE '.m2\repository\com\fasterxml\jackson\core'
$jacksonJars = @(
    (Join-Path $jacksonRoot 'jackson-databind\2.17.2\jackson-databind-2.17.2.jar'),
    (Join-Path $jacksonRoot 'jackson-core\2.17.2\jackson-core-2.17.2.jar'),
    (Join-Path $jacksonRoot 'jackson-annotations\2.17.2\jackson-annotations-2.17.2.jar')
)
foreach ($jar in $jacksonJars) {
    if (-not (Test-Path -LiteralPath $jar)) {
        throw "Missing compile dependency: $jar. Run mvn package in backend first."
    }
    Copy-Item -LiteralPath $jar -Destination $adapterLib -Force
}

Write-Host 'Compiling the isolated experiment adapter...'
$compileClasspath = "$backendClasses;$adapterLib\*"
javac -proc:none -encoding UTF-8 -cp $compileClasspath -d $adapterClasses $adapterSource
if ($LASTEXITCODE -ne 0) { throw 'Experiment adapter compilation failed.' }

$mode = if ($final) { 'final' } else { 'pilot' }
Write-Host "Starting local experiment mode: $mode"
python $pythonRunner --config $configPath --mode $mode
exit $LASTEXITCODE
