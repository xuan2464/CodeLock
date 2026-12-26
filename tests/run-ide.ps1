param([Parameter(Mandatory=$true)][string]$IDE, [string]$Jar="build/CodeLock/lib/CodeLock.jar")
$ErrorActionPreference = "Stop"
$homeDir = Join-Path $PSScriptRoot "../build/ide-test"
New-Item -ItemType Directory -Force $homeDir | Out-Null
$homeDir = (Resolve-Path $homeDir).Path
$dest = "$homeDir/plugins/CodeLock/lib"
$test = "$homeDir/test"
New-Item -ItemType Directory -Force $dest,"$test/META-INF","$homeDir/config/options","$homeDir/project" | Out-Null
$testJar = "$dest/CodeLock.jar"
Copy-Item -LiteralPath $Jar -Destination $testJar -Force
$xml = tar -xOf $testJar META-INF/plugin.xml
if ($LASTEXITCODE) {throw "Cannot read plugin"}
$xml.Replace('</extensions>', '<appStarter id="codelockCheck" implementation="local.codelock.IdeCheck" internal="true"/></extensions>') | Set-Content -Encoding utf8 "$test/META-INF/plugin.xml"
javac -encoding UTF-8 -proc:none -cp "$testJar;$IDE/lib/*" -d $test "$PSScriptRoot/IdeCheck.java"
if ($LASTEXITCODE) {throw "Test compilation failed"}
jar uf $testJar -C $test .
if ($LASTEXITCODE) {throw "Test packaging failed"}
$launch = (Get-Content -Raw "$IDE/product-info.json" | ConvertFrom-Json).launch[0]
# Place the entire JVM command line in an argfile to stay below Windows limits.
$vm = @(Get-Content "$IDE/bin/pycharm64.exe.vmoptions" | Where-Object {$_ -notlike '-Xmx*'})
$vm += $launch.additionalJvmArguments | ForEach-Object { $_.Replace('%IDE_HOME%',$IDE) }
$vm += @('-Xmx1200m','-Djava.awt.headless=true','-Dsplash=false',"-Didea.home.path=$IDE",
  "-Didea.config.path=$homeDir/config", "-Didea.system.path=$homeDir/system",
  "-Didea.plugins.path=$homeDir/plugins", "-Didea.log.path=$homeDir/log",
  "-Dcodelock.fixture=$homeDir/project",'-Didea.is.internal=false','-Didea.initially.ask.config=false',
  '-cp',(($launch.bootClassPathJarNames | ForEach-Object {"$IDE/lib/$_"}) -join ';'),
  'com.intellij.idea.Main','codelockCheck')
$extra = @($vm | Where-Object { $_.Contains($homeDir) })
$vm | Where-Object { !$_.Contains($homeDir) } | ForEach-Object { '"' + $_.Replace('\','/').Replace('"','') + '"' } | Set-Content -Encoding utf8 "$homeDir/args.txt"
& "$IDE/jbr/bin/java.exe" @extra "@$homeDir/args.txt"
if ($LASTEXITCODE) {throw "IDE check failed ($LASTEXITCODE)"}
