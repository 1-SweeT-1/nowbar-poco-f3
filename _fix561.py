import pathlib, subprocess

p = pathlib.Path('app/src/main/java/com/sweet/nowbar/ui/MainActivity.kt')
lines = p.read_text('utf-8').splitlines()
fixed = []
for idx, line in enumerate(lines, start=1):
    if idx == 561 and line.strip() == '}':
        continue
    fixed.append(line)
p.write_text('\n'.join(fixed) + '\n', 'utf-8')
print('FIXED_EXTRA_BRACE_561')
subprocess.run(['git', 'add', '-A'])
subprocess.run(['git', 'commit', '-m', 'fix(ui): remove stray closing brace at line 561 in MainActivity'])
subprocess.run(['git', 'push', 'origin', 'main'])
