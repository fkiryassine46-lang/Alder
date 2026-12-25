f=open(r'app\src\main\java\dev\alder\TvActivity.kt','rb')
c=f.read(); f.close()

# Supprimer le listener sur fullscreenContainer
old1=b'        fullscreenContainer?.setOnClickListener {\n            if (packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) showFullscreenInfoBar() else exitFullscreen()\n        }'
new1=b''
c=c.replace(old1,new1,1)

# Modifier le listener sur inlinePlayerView pour gerer les 2 etats
old2=b'            pv.isClickable = true; pv.setOnClickListener { enterFullscreen() }'
new2=b'            pv.isClickable = true; pv.setOnClickListener {\n                if (isFullscreen) { if (packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) showFullscreenInfoBar() else exitFullscreen() } else enterFullscreen()\n            }'
c=c.replace(old2,new2,1)

open(r'app\src\main\java\dev\alder\TvActivity.kt','wb').write(c)
print('OK')
