<#
.SYNOPSIS
Renders design/icon/cutvia-icon.xaml into windows/NexCut.ico (16, 24, 32, 48, 64, 128 and 256 px)
and optional PNG previews. Uses WPF, so it runs on Windows only.
.EXAMPLE
pwsh design/icon/Build-Ico.ps1
pwsh design/icon/Build-Ico.ps1 -PreviewDir $env:TEMP\cutvia-icon
#>
param(
    [string]$Xaml = (Join-Path $PSScriptRoot 'cutvia-icon.xaml'),
    [string]$Output = (Join-Path $PSScriptRoot '..\..\windows\NexCut.ico'),
    [string]$PreviewDir
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName PresentationCore, PresentationFramework, WindowsBase

function Get-IconPng([System.Windows.Media.Drawing]$Drawing, [int]$Size) {
    $visual = [System.Windows.Media.DrawingVisual]::new()
    $context = $visual.RenderOpen()
    $context.PushTransform([System.Windows.Media.ScaleTransform]::new($Size / 108.0, $Size / 108.0))
    $context.DrawDrawing($Drawing)
    $context.Pop()
    $context.Close()
    $bitmap = [System.Windows.Media.Imaging.RenderTargetBitmap]::new($Size, $Size, 96, 96,
        [System.Windows.Media.PixelFormats]::Pbgra32)
    $bitmap.Render($visual)
    $encoder = [System.Windows.Media.Imaging.PngBitmapEncoder]::new()
    $encoder.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($bitmap))
    $stream = [System.IO.MemoryStream]::new()
    $encoder.Save($stream)
    return , $stream.ToArray()
}

$drawing = [System.Windows.Markup.XamlReader]::Parse((Get-Content -Raw -LiteralPath $Xaml))
$sizes = 16, 24, 32, 48, 64, 128, 256
$images = foreach ($size in $sizes) { , (Get-IconPng $drawing $size) }

# ICO container with PNG-compressed entries (supported since Windows Vista).
$out = [System.IO.MemoryStream]::new()
$writer = [System.IO.BinaryWriter]::new($out)
$writer.Write([uint16]0); $writer.Write([uint16]1); $writer.Write([uint16]$sizes.Count)
$offset = 6 + 16 * $sizes.Count
for ($i = 0; $i -lt $sizes.Count; $i++) {
    $edge = if ($sizes[$i] -ge 256) { 0 } else { $sizes[$i] }
    $writer.Write([byte]$edge); $writer.Write([byte]$edge)
    $writer.Write([byte]0); $writer.Write([byte]0)
    $writer.Write([uint16]1); $writer.Write([uint16]32)
    $writer.Write([uint32]$images[$i].Length); $writer.Write([uint32]$offset)
    $offset += $images[$i].Length
}
foreach ($image in $images) { $writer.Write($image) }
$writer.Flush()
$target = [System.IO.Path]::GetFullPath($Output)
[System.IO.File]::WriteAllBytes($target, $out.ToArray())
"Wrote $target ($($sizes -join ', ') px)"

if ($PreviewDir) {
    New-Item -ItemType Directory -Force $PreviewDir | Out-Null
    foreach ($size in 48, 512) {
        $file = Join-Path $PreviewDir "nexcut-$size.png"
        [System.IO.File]::WriteAllBytes($file, (Get-IconPng $drawing $size))
        "Preview $file"
    }
}
