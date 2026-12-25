f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'        val videoId = intent.getStringExtra("videoId")!!\r\n        val languages = StreamsResolver.automaticLanguages'
new=b'        val videoId = run {\r\n            val raw = intent.getStringExtra("videoId")!!\r\n            val meta = intent.getStringExtra("id").orEmpty()\r\n            if (!raw.startsWith("tt") && meta.startsWith("tt")) meta else raw\r\n        }\r\n        val languages = StreamsResolver.automaticLanguages'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c); print('OK')
else: print('non trouve:', repr(c[c.find(b'val videoId'):c.find(b'val videoId')+80]))
