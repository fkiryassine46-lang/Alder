f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'(own + lent).firstOrNull { "cinemeta" in it.transportUrl.lowercase() }'
new=b'(if (ZenStream.authToken != null) ZenStream.addons else (own + lent)).firstOrNull { "cinemeta" in it.transportUrl.lowercase() }'
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c)
    print('OK')
else:
    print('non trouve - cherche pattern:')
    idx=c.find(b'firstOrNull { "cinemeta"')
    if idx>=0: print(repr(c[idx-20:idx+80]))
