f=open(r'app\src\main\java\dev\alder\StreamsActivity.kt','rb')
c=f.read(); f.close()

# 1. Changer le background() pour retourner Triple avec ID resolu
old1=b'            StreamsResolver.mergeStreamAddons(own, lent, type, videoId) to\n                (own.any { !it.official } || lent.isNotEmpty())\n        }) { result ->\n            val (addons, anyStreams) = result.getOrElse {'
new1=b'            val resolvedId = if (videoId.isEmpty() || !videoId.startsWith("tt")) {\n                runCatching {\n                    (own + lent).firstOrNull { "cinemeta" in it.transportUrl.lowercase() }\n                        ?.search(name)?.firstOrNull()?.id\n                }.getOrNull()?.takeIf { it.isNotEmpty() } ?: videoId\n            } else videoId\n            Triple(StreamsResolver.mergeStreamAddons(own, lent, type, resolvedId),\n                own.any { !it.official } || lent.isNotEmpty(),\n                resolvedId)\n        }) { result ->\n            val (addons, anyStreams, resolvedVideoId) = result.getOrElse {'
if old1 in c: c=c.replace(old1,new1,1); print('1 OK')
else: print('1 non trouve')

# 2. addon.streams avec resolvedVideoId
old2=b'background({ addon.streams(type, videoId, allowTorrents = supportsTorrentPlayback) })'
new2=b'background({ addon.streams(type, resolvedVideoId, allowTorrents = supportsTorrentPlayback) })'
if old2 in c: c=c.replace(old2,new2,1); print('2 OK')
else: print('2 non trouve')

# 3. rank() dans tryStart()
old3=b'val best = rank(ready.filter { it.isVideo && wanted(it) }, videoId)'
new3=b'val best = rank(ready.filter { it.isVideo && wanted(it) }, resolvedVideoId)'
if old3 in c: c=c.replace(old3,new3,1); print('3 OK')
else: print('3 non trouve')

# 4. rank() pour available
old4=b'val ranked = rank(available.map { it.first }, videoId)'
new4=b'val ranked = rank(available.map { it.first }, resolvedVideoId)'
if old4 in c: c=c.replace(old4,new4,1); print('4 OK')
else: print('4 non trouve')

open(r'app\src\main\java\dev\alder\StreamsActivity.kt','wb').write(c)
