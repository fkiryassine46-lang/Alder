f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()
old=b'        val type = intent.getStringExtra("type") ?: "movie"'
new=b'        val type = intent.getStringExtra("type")?.takeIf { it.isNotEmpty() } ?: "movie"'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c); print('StreamsActivity OK')
else: print('StreamsActivity non trouve')

f=open(r'app\src\main\java\dev\alder\DetailsActivity.kt','rb')
c=f.read(); f.close()
old=b'    private val type by lazy { intent.getStringExtra("type") ?: "movie" }'
new=b'    private val type by lazy { intent.getStringExtra("type")?.takeIf { it.isNotEmpty() } ?: "movie" }'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\DetailsActivity.kt','wb').write(c); print('DetailsActivity OK')
else: print('DetailsActivity non trouve')

f=open(r'app\src\main\java\dev\alder\Addon.kt','rb')
c=f.read(); f.close()
old=b'fun List<JSONObject>.metas(): List<Meta> = mapNotNull { runCatching { Meta(it) }.getOrNull() }'
new=b'fun List<JSONObject>.metas(catalogType: String = ""): List<Meta> = mapNotNull { json ->\n    val enriched = if (catalogType.isNotEmpty() && !json.has("type")) json.apply { put("type", catalogType) } else json\n    runCatching { Meta(enriched) }.getOrNull()\n}'
if old in c:
    c=c.replace(old,new,1); open(r'app\src\main\java\dev\alder\Addon.kt','wb').write(c); print('Addon.kt metas OK')
else: print('Addon.kt metas non trouve')
