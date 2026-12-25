f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'        val type = intent.getStringExtra("type") ?: "movie"\r\n        val videoId = intent.getStringExtra("videoId")!!'
new=b'        val type = intent.getStringExtra("type") ?: "movie"\r\n        val videoId = run {\r\n            val raw = intent.getStringExtra("videoId")!!\r\n            val meta = intent.getStringExtra("id").orEmpty()\r\n            if (!raw.startsWith("tt") && meta.startsWith("tt")) meta else raw\r\n        }'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c); print('OK')
else: print('non trouve')
