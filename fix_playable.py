f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()

# Filtre dans available (affichage)
old1=b'                .filter { it.isVideo && it.playableOn(tv) }.map { it to addon.name } }'
new1=b'                .filter { it.isVideo }.map { it to addon.name } }'
c=c.replace(old1,new1,1)

# Filtre dans tryStart (auto-play)
old2=b'                val best = rank(ready.filter { it.isVideo && it.playableOn(tv) && wanted(it) }, videoId)'
new2=b'                val best = rank(ready.filter { it.isVideo && wanted(it) }, videoId)'
c=c.replace(old2,new2,1)

open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c)
print('OK replaced:',c.count(b'playableOn(tv)'))
