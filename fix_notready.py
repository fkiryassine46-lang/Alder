f=open(r'app\src\main\java\dev\alder\PlayerActivity.kt','rb')
c=f.read(); f.close()
old=b'    private fun zenStreamNotReady(url: String, s: Stream): Boolean =\r\n        TorrentSource.isTorrentUrl(url) ||\r\n        s.title.contains("Torrent is being downloaded", ignoreCase = true) ||\r\n        s.description.contains("Torrent is being downloaded", ignoreCase = true)'
new=b'    private fun zenStreamNotReady(url: String, s: Stream): Boolean =\r\n        TorrentSource.isTorrentUrl(url) ||\r\n        (url.isEmpty() && s.torrent != null) ||\r\n        s.title.contains("Torrent is being downloaded", ignoreCase = true) ||\r\n        s.description.contains("Torrent is being downloaded", ignoreCase = true)'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\PlayerActivity.kt','wb').write(c); print('OK')
else: print('non trouve - essai LF')
