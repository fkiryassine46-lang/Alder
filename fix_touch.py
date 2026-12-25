f=open(r'app\src\main\java\dev\alder\TvActivity.kt','rb')
c=f.read(); f.close()

# 1. Listener sur mini-video : toucher -> plein ecran
old1=b'val pv = PlayerView(this); pv.player = exoPlayer; pv.useController = false; pv.isFocusable = false; inlinePlayerView = pv'
new1=b'val pv = PlayerView(this); pv.player = exoPlayer; pv.useController = false; pv.isFocusable = false; inlinePlayerView = pv\n            pv.isClickable = true; pv.setOnClickListener { enterFullscreen() }'
c=c.replace(old1,new1,1)

# 2. Listener sur fullscreen : toucher -> revenir liste chaines
old2=b'        root.addView(fullscreenContainer, FrameLayout.LayoutParams(-1, -1))\n        showFullscreenInfoBar()'
new2=b'        root.addView(fullscreenContainer, FrameLayout.LayoutParams(-1, -1))\n        fullscreenContainer?.setOnClickListener { exitFullscreen() }\n        showFullscreenInfoBar()'
c=c.replace(old2,new2,1)

open(r'app\src\main\java\dev\alder\TvActivity.kt','wb').write(c)
print('OK')
