f=open(r'app\src\main\java\dev\alder\TvActivity.kt','rb')
c=f.read(); f.close()
old=b'        fullscreenContainer?.setOnClickListener { exitFullscreen() }'
new=b'        fullscreenContainer?.setOnClickListener {\n            if (packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) showFullscreenInfoBar() else exitFullscreen()\n        }'
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\TvActivity.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
