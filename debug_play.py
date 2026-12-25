f=open(r'app\src\main\java\dev\alder\MainActivity.kt','rb')
c=f.read(); f.close()
old=b'    private fun play(item: Item, pick: Boolean = false) {\n        if (resolvingStreams != null) return\n        val videoId = item.videoId ?: item.id'
new=b'    private fun play(item: Item, pick: Boolean = false) {\n        if (resolvingStreams != null) return\n        android.widget.Toast.makeText(this, "PLAY id= type= vidId=", android.widget.Toast.LENGTH_LONG).show()\n        val videoId = item.videoId ?: item.id'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\MainActivity.kt','wb').write(c); print('OK')
else: print('non trouve')
