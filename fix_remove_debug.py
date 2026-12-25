f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'"0 source (id=\ type=\ name=\PATH)"'
new=b'getString(if (anyStreams) R.string.streams_none_for_kind else R.string.streams_no_addons)'
if old in c: c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c); print('OK debug retire')
else: print('non trouve')
