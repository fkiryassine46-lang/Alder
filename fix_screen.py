f=open(r'app\src\main\java\dev\alder\Screen.kt','r',encoding='latin-1')
c=f.read(); f.close()
old='    override fun onCreate(savedInstanceState: android.os.Bundle?) {\n        super.onCreate(savedInstanceState)'
ins='    protected fun hideSystemUI() {\n        window.decorView.systemUiVisibility = (\n            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or\n            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or\n            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or\n            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or\n            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or\n            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE\n        )\n    }\n\n    override fun onWindowFocusChanged(hasFocus: Boolean) {\n        super.onWindowFocusChanged(hasFocus)\n        if (hasFocus) hideSystemUI()\n    }\n\n    ' + old + '\n        hideSystemUI()'
if old in c:
    c=c.replace(old,ins,1)
    open(r'app\src\main\java\dev\alder\Screen.kt','w',encoding='latin-1').write(c)
    print('OK')
else:
    print('non trouve'); print(repr(c[c.find('override fun onCreate'):c.find('override fun onCreate')+120]))
