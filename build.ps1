param([Parameter(Mandatory=$true)][string]$IDE)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $base = 'CodeLock-1.5.1.zip'
    if ((Get-FileHash $base).Hash -ne 'BA615445637B8059A90D42636DEC8485299ADCD6F5BD98720A6BD987AE09C3C4') {
        throw 'Expected the original CodeLock 1.5.1 package'
    }
    $out = 'build/CodeLock/lib/CodeLock.jar'
    $work = "build/patch-$([guid]::NewGuid())"
    New-Item -ItemType Directory -Force $work | Out-Null
    tar -xf $base -C build
    if ($LASTEXITCODE) {throw 'Cannot extract ZIP'}
    tar -xf $out -C $work 'local/codelock/Lock.class' 'local/codelock/Lock$Type.class' META-INF/plugin.xml
    if ($LASTEXITCODE) {throw 'Cannot extract classes'}
    $xml = "$work/META-INF/plugin.xml"
    (Get-Content -Raw -Encoding utf8 $xml).Replace('<version>1.5.1</version>', '<version>1.5.2</version>') |
        Set-Content -NoNewline -Encoding utf8 $xml
    $cp = "$out;$IDE/lib/*"
    javac -proc:none -encoding UTF-8 -cp $cp -d $work fix/Gaps.java fix/GapInput.java
    if ($LASTEXITCODE) {throw 'Compilation failed'}
    java -cp "$work;$cp" fix/InputPatch.java $work
    if ($LASTEXITCODE) {throw 'Patch failed'}
    jar uf $out -C $work .
    if ($LASTEXITCODE) {throw 'Cannot update JAR'}
    jar --create --file CodeLock-1.5.2.zip --no-manifest -C build CodeLock/lib/CodeLock.jar
    if ($LASTEXITCODE) {throw 'Cannot create ZIP'}
} finally {
    Pop-Location
}
