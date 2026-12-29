# Run agent metrics after a merge

From the Pulse checkout root in PowerShell, run the following with Python 3, CodeBurn via npx, and GitHub CLI authenticated for Pulse. Adjust `$script` if the agent-metrics checkout lives elsewhere.

```powershell
$script = "$HOME\repos\agent-metrics\metrics.py"
$pulse = (Get-Location).Path
$root = "$HOME\.agent-metrics\projects\pulse"
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$sessions = "$root\raw\sessions-$stamp.json"
$report = "$root\reports\report-$stamp.md"

if (!(Test-Path -LiteralPath $script -PathType Leaf)) { throw "Missing $script" }
[System.IO.Directory]::CreateDirectory("$root\raw") | Out-Null
[System.IO.Directory]::CreateDirectory("$root\reports") | Out-Null

$json = npx codeburn sessions --format json
if ($LASTEXITCODE -ne 0 -or !$json) { throw 'CodeBurn export failed' }
$json | Out-File -LiteralPath $sessions -Encoding utf8 -NoClobber -ErrorAction Stop

$result = python $script $sessions $pulse
if ($LASTEXITCODE -ne 0 -or !$result) { throw 'Agent metrics failed' }
$result | Out-File -LiteralPath $report -Encoding utf8 -NoClobber -ErrorAction Stop
notepad.exe $report
```

To rerun an existing snapshot, set `$sessions` to its path and run `python $script $sessions $pulse` to print the report. The script looks up current PR metadata through `gh`.

Use the full sessions export, not `--by-pr`. Keep both files private and outside Git. Snapshots can contain the same sessions, so never add reports together. Check unmatched, ambiguous and excluded sessions before comparing PRs. Reported costs can be partial estimates, and unexplained zeroes do not establish free usage.
