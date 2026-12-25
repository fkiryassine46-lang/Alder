f=open(r'app\src\main\java\dev\alder\TorrentSource.kt','rb')
c=f.read(); f.close()
old=b'internal val supportsTorrentPlayback get() = ZenStream.authToken != null'
new=b'internal val supportsTorrentPlayback get() = true'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\TorrentSource.kt','wb').write(c); print('OK')
else: print('non trouve:', repr(c[c.find(b'supportsTorrentPlayback'):c.find(b'supportsTorrentPlayback')+60]))
