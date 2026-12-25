f=open(r'app\src\main\java\dev\alder\TvActivity.kt','rb')
c=f.read(); f.close()
old=b'''    private fun enterFullscreen() {
        if (inlinePlayerView == null) return
        isFullscreen = true
        inlinePlayerView?.player = null
        (inlinePlayerView?.parent as? ViewGroup)?.removeView(inlinePlayerView)
        fullscreenContainer = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()); addView(inlinePlayerView, FrameLayout.LayoutParams(-1, -1)) }
        root.addView(fullscreenContainer, FrameLayout.LayoutParams(-1, -1))
        main.post { inlinePlayerView?.player = exoPlayer; showFullscreenInfoBar() }
    }'''
new=b'''    private fun enterFullscreen() {
        if (inlinePlayerView == null) return
        isFullscreen = true
        (inlinePlayerView?.parent as? ViewGroup)?.removeView(inlinePlayerView)
        fullscreenContainer = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()); addView(inlinePlayerView, FrameLayout.LayoutParams(-1, -1)) }
        root.addView(fullscreenContainer, FrameLayout.LayoutParams(-1, -1))
        showFullscreenInfoBar()
    }'''
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\TvActivity.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
