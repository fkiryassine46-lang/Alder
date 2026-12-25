f=open(r'app\src\main\java\dev\alder\Screen.kt','rb')
c=f.read(); f.close()
old=b'"  \xb7  "'
new=b'"  |  "'
if old in c:
    c=c.replace(old,new,1)
    open(r'app\src\main\java\dev\alder\Screen.kt','wb').write(c)
    print('OK')
else:
    print('non trouve')
