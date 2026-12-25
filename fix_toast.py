f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'        val name = intent.getStringExtra("name") ?: ""'
new=b'        android.widget.Toast.makeText(this, "type= videoId= meta=", android.widget.Toast.LENGTH_LONG).show()\n        val name = intent.getStringExtra("name") ?: ""'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c); print('OK')
else: print('non trouve')
