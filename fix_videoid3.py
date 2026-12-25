f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'        val videoId = intent.getStringExtra("videoId")!!\n        val languages = StreamsResolver.automaticLanguages'
new=b'        val videoId = run {\n            val raw = intent.getStringExtra("videoId")!!\n            val meta = intent.getStringExtra("id").orEmpty()\n            if (!raw.startsWith("tt") && meta.startsWith("tt")) meta else raw\n        }\n        val languages = StreamsResolver.automaticLanguages'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c); print('OK')
else: print('non trouve')
