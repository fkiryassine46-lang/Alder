import os, glob
files = glob.glob(r'app\src\main\java\dev\alder\*.kt')
for path in files:
    with open(path,'rb') as f:
        data=f.read()
    try:
        data.decode('utf-8')
    except UnicodeDecodeError as e:
        print(f'{path}:{e.start}: {repr(data[e.start-5:e.start+5])}')
