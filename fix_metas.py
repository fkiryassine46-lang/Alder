f=open(r'app\src\main\java\dev\alder\Addon.kt','rb')
c=f.read(); f.close()
# Ligne 93: catalog() with genre
c=c.replace(b'.inLanguage().metas()', b'.inLanguage().metas(c.type)')
# Ligne 100: savedCatalog
c=c.replace(b'?.objects()?.inLanguage(offline = true)?.metas()', b'?.objects()?.inLanguage(offline = true)?.metas(c.type)')
open(r'app\src\main\java\dev\alder\Addon.kt','wb').write(c)
print('Done, verif:')
import re
for m in re.finditer(rb'\.metas\([^)]*\)', c): print(m.group().decode())
