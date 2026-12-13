param(
    [string]$RawVideo = "$PSScriptRoot/raw.mp4",
    [string]$CaptureDirectory = "$PSScriptRoot/capture",
    [string]$Output = "$PSScriptRoot/SanNha-Demo-DayDu.mp4"
)
$ErrorActionPreference = 'Stop'
$ffmpeg = Join-Path $PSScriptRoot 'tools/package/ffmpeg.exe'
if (-not (Test-Path -LiteralPath $ffmpeg)) { throw 'FFmpeg is required in demo-video/tools/package/ffmpeg.exe.' }
$events = @(Get-Content -LiteralPath (Join-Path $CaptureDirectory 'events.json') -Raw -Encoding UTF8 | ConvertFrom-Json)
$duration = [double]::Parse((Get-Content -LiteralPath (Join-Path $CaptureDirectory 'duration.txt') -Raw),[Globalization.CultureInfo]::InvariantCulture)
$invariant = [Globalization.CultureInfo]::InvariantCulture
function Stamp([double]$seconds, [bool]$srt = $false) {
    $t = [TimeSpan]::FromSeconds($seconds)
    if ($srt) { return '{0:00}:{1:00}:{2:00},{3:000}' -f [int][Math]::Floor($t.TotalHours),$t.Minutes,$t.Seconds,$t.Milliseconds }
    return '{0}:{1:00}:{2:00}.{3:00}' -f [int][Math]::Floor($t.TotalHours),$t.Minutes,$t.Seconds,[int][Math]::Floor($t.Milliseconds/10)
}
function EscapeAss([string]$value) { return $value.Replace('\','/').Replace('{','(').Replace('}',')').Replace("`r",'').Replace("`n",'\N') }
function Wrap([string]$value, [int]$limit) {
    $lines = [Collections.Generic.List[string]]::new()
    $line = ''
    foreach ($word in ($value -split '\s+')) {
        if (($line.Length+$word.Length+1) -gt $limit -and $line) { $lines.Add($line); $line = $word }
        elseif ($line) { $line += ' '+$word } else { $line = $word }
    }
    if ($line) { $lines.Add($line) }
    return $lines -join '\N'
}
$ass = [Collections.Generic.List[string]]::new()
$ass.Add(@'
[Script Info]
ScriptType: v4.00+
PlayResX: 1080
PlayResY: 1920
WrapStyle: 0
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Brand,Segoe UI,25,&H009CE1AF,&H009CE1AF,&H00222E0D,&H00222E0D,-1,0,0,0,100,100,3,0,1,0,0,8,50,50,16,1
Style: Chapter,Segoe UI,21,&H009CE1AF,&H009CE1AF,&H00222E0D,&H00222E0D,-1,0,0,0,100,100,2,0,1,0,0,8,45,45,49,1
Style: Title,Segoe UI,34,&H00FFFFFF,&H00FFFFFF,&H00222E0D,&H00222E0D,-1,0,0,0,100,100,0,0,1,0,0,8,40,40,82,1
Style: Caption,Segoe UI,29,&H00FFFFFF,&H00FFFFFF,&H00222E0D,&H00222E0D,0,0,0,0,100,100,0,0,1,0,0,8,70,70,1775,1
Style: Footer,Segoe UI,18,&H009EB6A8,&H009EB6A8,&H00222E0D,&H00222E0D,0,0,0,0,100,100,1,0,1,0,0,8,40,40,1883,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
'@)
$endAll = Stamp $duration
$ass.Add("Dialogue: 0,0:00:00.00,$endAll,Brand,,0,0,0,,SÂN NHÀ / DEMO ỨNG DỤNG ANDROID")
$ass.Add("Dialogue: 0,0:00:00.00,$endAll,Footer,,0,0,0,,DỮ LIỆU TRÌNH DIỄN RIÊNG · SQLITE CỤC BỘ")
$srt = [Collections.Generic.List[string]]::new()
$chapters = [Collections.Generic.List[string]]::new()
$chapters.Add(';FFMETADATA1')
$chapters.Add('title=Sân Nhà - Demo đầy đủ giao diện và tính năng')
$chapters.Add('comment=Quay ứng dụng thật trên máy giả lập; dữ liệu trình diễn được tạo riêng. Không thực hiện giao dịch ngân hàng.')
$outline = [Collections.Generic.List[string]]::new()
$outline.Add('# Video demo Sân Nhà')
$outline.Add('')
$outline.Add('Bản quay trực tiếp ứng dụng Android, có phụ đề tiếng Việt, không giọng đọc. Dữ liệu trình diễn được tách riêng với dữ liệu của người dùng.')
$outline.Add('')
$outline.Add('| Thời gian | Phần | Nội dung |')
$outline.Add('| --- | --- | --- |')
for ($i=0; $i -lt $events.Count; $i++) {
    $event = $events[$i]
    $start = [Math]::Max(0,[double]$event.start)
    $end = if ($i+1 -lt $events.Count) { [double]$events[$i+1].start } else { $duration }
    $a = Stamp $start; $b = Stamp $end
    $ass.Add("Dialogue: 1,$a,$b,Chapter,,0,0,0,,$(EscapeAss $event.chapter)")
    $ass.Add("Dialogue: 1,$a,$b,Title,,0,0,0,,$(Wrap (EscapeAss $event.title) 54)")
    $ass.Add("Dialogue: 1,$a,$b,Caption,,0,0,0,,$(Wrap (EscapeAss $event.caption) 62)")
    $srt.Add(($i+1).ToString()); $srt.Add("$(Stamp $start $true) --> $(Stamp $end $true)")
    $srt.Add("$($event.title)`n$($event.caption)"); $srt.Add('')
    $chapters.Add('[CHAPTER]'); $chapters.Add('TIMEBASE=1/1000')
    $chapters.Add('START='+[int][Math]::Floor($start*1000)); $chapters.Add('END='+[int][Math]::Floor($end*1000))
    $chapters.Add('title='+$event.title.Replace('=','-').Replace(';',','))
    $outline.Add('| '+([TimeSpan]::FromSeconds($start).ToString('mm\:ss'))+' | '+$event.chapter+' | '+$event.title+' |')
}
$utf8 = [Text.UTF8Encoding]::new($false)
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'subtitles.ass'),$ass,$utf8)
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'SanNha-Demo-DayDu.srt'),$srt,$utf8)
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'chapters.ffmeta'),$chapters,$utf8)
[IO.File]::WriteAllLines((Join-Path $PSScriptRoot 'NoiDung-Video.md'),$outline,$utf8)
Push-Location $PSScriptRoot
try {
    & $ffmpeg -y -hide_banner -loglevel warning -i $RawVideo -f ffmetadata -i chapters.ffmeta `
        -filter_complex '[0:v]scale=720:1600,setsar=1[phone];color=c=0x0D2E22:s=1080x1920:r=30[bg];[bg][phone]overlay=180:140:shortest=1,ass=subtitles.ass[out]' `
        -map '[out]' -map_metadata 1 -map_chapters 1 -an -t ($duration.ToString('F3',$invariant)) `
        -c:v libx264 -preset veryfast -crf 21 -pix_fmt yuv420p -r 30 -movflags +faststart $Output
    if ($LASTEXITCODE -ne 0) { throw 'Video rendering failed.' }
} finally { Pop-Location }
Get-Item -LiteralPath $Output | Select-Object FullName,Length
