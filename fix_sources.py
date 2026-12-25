# 1. supportsTorrentPlayback = true si ZenStream+RD
f=open(r'app\src\main\java\dev\alder\TorrentSource.kt','rb')
c=f.read(); f.close()
old=b'internal val supportsTorrentPlayback get() = false // engine removed'
new=b'internal val supportsTorrentPlayback get() = ZenStream.rdKey != null'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\TorrentSource.kt','wb').write(c); print('TorrentSource OK')
else: print('TorrentSource non trouve')

# 2. zenStreamNotReady detecte url vide + torrent
f=open(r'app\src\main\java\dev\alder\PlayerActivity.kt','rb')
c=f.read(); f.close()
old=b'    private fun zenStreamNotReady(url: String, s: Stream): Boolean =\n        TorrentSource.isTorrentUrl(url) ||\n        s.title.contains("Torrent is being downloaded", ignoreCase = true) ||\n        s.description.contains("Torrent is being downloaded", ignoreCase = true)'
new=b'    private fun zenStreamNotReady(url: String, s: Stream): Boolean =\n        TorrentSource.isTorrentUrl(url) ||\n        (url.isEmpty() && s.torrent != null) ||\n        s.title.contains("Torrent is being downloaded", ignoreCase = true) ||\n        s.description.contains("Torrent is being downloaded", ignoreCase = true)'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\PlayerActivity.kt','wb').write(c); print('PlayerActivity OK')
else: print('PlayerActivity non trouve')

# 3. StreamsActivity - retirer playableOn(tv)
f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old1=b'                .filter { it.isVideo && it.playableOn(tv) }.map { it to addon.name } }'
new1=b'                .filter { it.isVideo }.map { it to addon.name } }'
old2=b'                val best = rank(ready.filter { it.isVideo && it.playableOn(tv) && wanted(it) }, videoId)'
new2=b'                val best = rank(ready.filter { it.isVideo && wanted(it) }, videoId)'
c=c.replace(old1,new1,1).replace(old2,new2,1)
open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c)
print('StreamsActivity OK')
