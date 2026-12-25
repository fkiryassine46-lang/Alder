f=open(r'app\src\main\java\dev\alder\Screen.kt','rb')
c=f.read(); f.close()
old=b'    private fun frosted(d: Drawable?, keepPrevious: Boolean): Bitmap? {'
new=b'    private fun frosted(d: Drawable?, keepPrevious: Boolean): Bitmap? = null\n    private fun frosted_disabled(d: Drawable?, keepPrevious: Boolean): Bitmap? {'
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\Screen.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
