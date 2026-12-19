<#
  Cuts the BLS 4.0 nutrient database down to what the food tracker needs and writes it as CSV.

  Source:  https://www.blsdb.de/download  (Max Rubner-Institut, Bundeslebensmittelschluessel 4.0, CC BY 4.0)
  Output:  shared/src/commonMain/composeResources/files/bls.csv
           one line per food:  code;name;kcal;protein;carbs;fat   (per 100 g, '.' as decimal point)

  Run from the repo root:   .\tools\bls-to-csv.ps1
  The download is untrusted data: it is unpacked into a new temp folder and deleted afterwards.
#>
param(
    [string]$Out = (Join-Path $PSScriptRoot '..\shared\src\commonMain\composeResources\files\bls.csv')
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$ua = @{ 'User-Agent' = 'GenericClient/1.0' }
$work = Join-Path ([IO.Path]::GetTempPath()) ("bls-" + [guid]::NewGuid())
New-Item -ItemType Directory $work | Out-Null
try {
    # The page writes "/" as "&#47;", so decode before looking for the link.
    $page = [Net.WebUtility]::HtmlDecode((Invoke-WebRequest -UseBasicParsing -Headers $ua 'https://www.blsdb.de/download').Content)
    $href = [regex]::Match($page, 'href="([^"]*BLS[^"]*\.zip[^"]*)"').Groups[1].Value
    if (-not $href) { throw 'No BLS zip link found on the download page' }
    $zip = Join-Path $work 'bls.zip'
    Invoke-WebRequest -UseBasicParsing -Headers $ua ('https://www.blsdb.de' + $href) -OutFile $zip

    $z = [IO.Compression.ZipFile]::OpenRead($zip)
    $entry = $z.Entries | Where-Object { $_.Name -like 'BLS_4_0_Daten*.xlsx' } | Select-Object -First 1
    if (-not $entry) { throw 'The data file is not in the zip' }
    $xlsx = Join-Path $work 'data.xlsx'
    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $xlsx, $true)
    $z.Dispose()

    $x = [IO.Compression.ZipFile]::OpenRead($xlsx)
    function Read-Entry($name) {
        $r = New-Object IO.StreamReader($x.GetEntry($name).Open())
        try { $r.ReadToEnd() } finally { $r.Close() }
    }
    $strings = [regex]::Matches((Read-Entry 'xl/sharedStrings.xml'), '<si>(.*?)</si>', 'Singleline') |
        ForEach-Object { [Net.WebUtility]::HtmlDecode([regex]::Replace($_.Groups[1].Value, '<[^>]+>', '')) }
    $sheet = Read-Entry 'xl/worksheets/sheet1.xml'
    $x.Dispose()

    function Get-Cells($row) {
        $cells = @{}
        foreach ($m in [regex]::Matches($row, '<c r="([A-Z]+)\d+"([^>]*?)(?:/>|>(.*?)</c>)', 'Singleline')) {
            $v = [regex]::Match($m.Groups[3].Value, '<v>(.*?)</v>').Groups[1].Value
            if ($v -eq '') { continue }
            $cells[$m.Groups[1].Value] = if ($m.Groups[2].Value -match 't="s"') { $strings[[int]$v] } else { $v }
        }
        $cells
    }

    $rows = [regex]::Matches($sheet, '<row [^>]*>(.*?)</row>', 'Singleline')
    $head = Get-Cells $rows[0].Groups[1].Value
    function Find-Column($prefix) {
        $hit = $head.GetEnumerator() | Where-Object { $_.Value -like "$prefix*" -and $_.Value -notmatch 'Datenherkunft|Referenz' }
        if (@($hit).Count -ne 1) { throw "Expected exactly one column for '$prefix', found $(@($hit).Count)" }
        $hit.Key
    }
    $colKcal = Find-Column 'ENERCC '
    $colProtein = Find-Column 'PROT625 '
    $colCarbs = Find-Column 'CHO '
    $colFat = Find-Column 'FAT '
    "columns: kcal=$colKcal protein=$colProtein carbs=$colCarbs fat=$colFat"

    $inv = [Globalization.CultureInfo]::InvariantCulture
    $skipped = @{}
    function Format-Number($v) {
        if ($null -eq $v -or $v -eq '') { return '' }
        $n = 0.0
        # Text such as "n.b." means there is no value: leave it empty instead of guessing.
        if (-not [double]::TryParse($v, [Globalization.NumberStyles]::Float, $inv, [ref]$n)) { $skipped[$v] = 1 + $skipped[$v]; return '' }
        [Math]::Round($n, 2).ToString('0.##', $inv)
    }

    $lines = New-Object Collections.Generic.List[string]
    for ($i = 1; $i -lt $rows.Count; $i++) {
        $c = Get-Cells $rows[$i].Groups[1].Value
        $code = $c['A']
        $name = ($c['B'] -replace '[;"\r\n]', ' ').Trim()
        if (-not $code -or -not $name -or -not $c.ContainsKey($colKcal)) { continue }
        $lines.Add(($code, $name, (Format-Number $c[$colKcal]), (Format-Number $c[$colProtein]),
                (Format-Number $c[$colCarbs]), (Format-Number $c[$colFat])) -join ';')
    }

    if ($skipped.Count) { "skipped non-numeric values: " + (($skipped.GetEnumerator() | ForEach-Object { "'$($_.Key)' x$($_.Value)" }) -join ", ") }
    New-Item -ItemType Directory -Force (Split-Path $Out) | Out-Null
    [IO.File]::WriteAllText($Out, ($lines -join "`n") + "`n", (New-Object Text.UTF8Encoding $false))
    "wrote $($lines.Count) of $($rows.Count - 1) foods to $Out ({0:N0} bytes)" -f (Get-Item $Out).Length
}
finally {
    Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue
}
