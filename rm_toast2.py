f=open(r'app\src\main\java\dev\alder\MainActivity.kt','rb')
c=f.read(); f.close()
# Try both LF and CRLF variants
toast_lf=b'        android.widget.Toast.makeText(this, "PLAY id= type= vidId=", android.widget.Toast.LENGTH_LONG).show()\n'
toast_crlf=b'        android.widget.Toast.makeText(this, "PLAY id= type= vidId=", android.widget.Toast.LENGTH_LONG).show()\r\n'
if toast_lf in c:
    c=c.replace(toast_lf,b'',1); print('removed LF')
elif toast_crlf in c:
    c=c.replace(toast_crlf,b'',1); print('removed CRLF')
else: print('toast not found')
open(r'app\src\main\java\dev\alder\MainActivity.kt','wb').write(c)
