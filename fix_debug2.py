f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
# Remplacer le message "0 source" par un message avec l'ID pour debug
old=b'getString(if (anyStreams) R.string.streams_none_for_kind else R.string.streams_no_addons)'
new=b'"0 source (id= type= name=PATH)"'
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
    idx=c.find(b'streams_none_for_kind')
    if idx>=0: print(repr(c[idx-30:idx+80]))
