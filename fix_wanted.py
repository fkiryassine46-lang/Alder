f=open(r'app\src\main\java\dev\alder\StreamsResolver.kt','rb')
c=f.read(); f.close()
old=b'''    fun wanted(context: Context, s: Stream, maxHeight: Int = 0): Boolean {
        val limitHeight = maxHeight.takeIf { it > 0 } ?: Settings.maxHeight(context)
        val maxBytes = Settings.maxSizeGb(context) * 1_073_741_824L
        return (limitHeight == 0 || s.height == 0 || s.height <= limitHeight) &&
            (maxBytes == 0L || s.size == 0L || s.size <= maxBytes) &&
            (Settings.hdr(context) || !s.isHdr) && !s.cam
    }'''
new=b'''    fun wanted(context: Context, s: Stream, maxHeight: Int = 0): Boolean = true'''
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\StreamsResolver.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
