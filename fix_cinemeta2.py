f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
# Chercher le pattern exact (avec \r\n ou \n)
import re
old_pat = rb'(own \+ lent)\.firstOrNull \{ "cinemeta" in it\.transportUrl\.lowercase\(\) \}'
new_txt = b'(if (ZenStream.authToken != null) ZenStream.addons else (own + lent)).firstOrNull { "cinemeta" in it.transportUrl.lowercase() }'
m=re.search(old_pat, c)
if m:
    c=c[:m.start()]+new_txt+c[m.end():]
    open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
    # debug: show context
    idx=c.find(b'resolvedId')
    if idx>=0: print(repr(c[idx:idx+200]))
