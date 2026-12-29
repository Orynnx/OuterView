param([switch]$ExistingPackage)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
python verify_glass.py
if ($LASTEXITCODE) { throw 'Glass continuity check failed' }
if (!$ExistingPackage) {
    python make.py
    if ($LASTEXITCODE) { throw 'Build failed' }
}
python test.py
if ($LASTEXITCODE) { throw 'Simulation failed' }
ffprobe -v error -show_entries stream=width,height,nb_frames,duration preview.mp4
if ($LASTEXITCODE) { throw 'Preview validation failed' }
$lib=Get-ChildItem "$HOME\.gradle\caches\modules-2\files-2.1\org.jetbrains.kotlin\kotlin-stdlib" -Recurse -Filter 'kotlin-stdlib-2*.jar' | Select-Object -Last 1 -ExpandProperty FullName
$core = Join-Path $PSScriptRoot '../../core/build/intermediates'
$paths = @(
    "$core/runtime_library_classes_jar/debug/bundleLibRuntimeToJarDebug/classes.jar"
    "$core/built_in_kotlinc/debug/compileDebugKotlin/classes"
    "$core/runtime_library_classes_jar/release/bundleLibRuntimeToJarRelease/classes.jar"
    "$core/built_in_kotlinc/release/compileReleaseKotlin/classes"
)
$classes = $paths | Where-Object {
    if ($_ -like '*.jar') { Test-Path -LiteralPath $_ -PathType Leaf }
    else { Test-Path -LiteralPath "$_/org/orynnx/outerview/core/internal/RearWallpaperPackageValidator.class" }
} | Select-Object -First 1
if (!$classes -or !$lib) { throw 'Build the OuterView core library and Kotlin dependencies first' }
foreach ($file in 'Orynnx-StarNap.mrc') {
    java -cp "$classes;$lib" Inspect.java $file
    if ($LASTEXITCODE) { throw "Validator failed for $file" }
}
