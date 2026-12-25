f=open(r'app\src\main\java\dev\alder\TorrentSource.kt','rb')
c=f.read(); f.close()
old=b'internal val supportsTorrentPlayback get() = ZenStream.rdKey != null'
new=b'internal val supportsTorrentPlayback get() = ZenStream.authToken != null'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\TorrentSource.kt','wb').write(c); print('OK')
else: print('non trouve')
