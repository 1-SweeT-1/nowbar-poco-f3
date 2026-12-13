import pathlib, subprocess

p = pathlib.Path('app/src/main/java/com/sweet/nowbar/ui/MainActivity.kt')
lines = p.read_text('utf-8').splitlines()
cleaned = [
    l for l in lines
    if 'val dSw=makeSwitch(' not in l and 'val fSw=makeSwitch(' not in l
]
p.write_text('\n'.join(cleaned) + '\n', 'utf-8')
print('FIXED_558_559')
subprocess.run(['git', 'add', '-A'])
subprocess.run(['git', 'commit', '-m', 'fix(ui): remove broken dSw/fSw lines in MainActivity'])
subprocess.run(['git', 'push', 'origin', 'main'])
