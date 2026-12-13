# 接口实测报告（2026-12-13 16:23–16:35 +08:00）

实测环境：Windows / curl.exe 7.55.1 (WinSSL) / Python 3.12.7；出口 IP 归属地 HK（B1 的 `ip_region=HK`）。
全部请求为真实网络请求，未登录任何账号、未提交任何个人凭据。

统一 UA / Referer：

| 目标 | User-Agent | Referer |
|---|---|---|
| 网易云 | `Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36` | `https://music.163.com/` |
| Bilibili | `Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36` | `https://www.bilibili.com/` |

> ⚠️ PowerShell 下的编码坑（实测踩到，务必写进 Kotlin 实现说明）：`curl.exe --data-urlencode "s=初音ミク"` 在 pwsh 里会被按 GBK 拆字节，服务端收到乱码，返回**与关键词完全无关**的歌曲。凡带中文的参数一律先自己百分号编码，用纯 ASCII 字面量发出去。`初音ミク` = `%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF`，`初音` = `%E5%88%9D%E9%9F%B3`。

---

## A 网易云音乐

### A1 搜索

**写法一（失败）：`GET /api/search/get/web`**

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  "https://music.163.com/api/search/get/web?s=%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF&type=1&offset=0&limit=5"
```

HTTP 200，14378 字节，但 `result` 是**加密后的 hex 串**，不是明文 JSON：

```json
{"result":"35b1748964af8a7c1d883e3a6f3c773b3d96815d2d137486dea0890d6f668c64b4ab3bc01d86f6d7143a654e66de2162142ced62dfcc6f95ec944ef5a4d3782a3ce294dfd5ba6a4d11a2650717846c1fac277ba8a42a0950bed03a18729b8c406ac207106839ab2c1589408b442e2d74e2d61cb1b8cf96155bec14e58cc6a81f3b24e645cc91aa528a037a6ab5baf577665ffc8c01daa21d1acd896bd3c295a8f948ba07524e3b02dfafef593a5374fb899d07a2878d2b0a64f49df595fbbac9e48a6275a0be6abcde9fb1433cda5db3332e19dd3ec5f100fd44ebb1e78d0e39aa7fb53e9b484355ee3e79244e7b383212ca38a58acd9199dd76d99b4e2a09c749a3fb7e5f0aa0fd5116e47cf5e759b0b53a05526064e13a4df96958f007771ab64211accc74149d9e9747fb48aada30e60bd2de7464a57732d8a1c7ff6e891974afb4e8a7ffa83ca36db3aaea132c73fd73402cef62b315de641ee90ea030ec3cc1f27196f4cf05c50c9e1c32af72ec2206f40c30a7bb64f6bc12442faaf5c94553d196a51c5c4e4d96d","abroad":true,"code":200,"trp":{"rules":[...]}}
```

**结论：不可用（明文），已弃用。**

**写法二（成功，采用）：`POST /api/cloudsearch/pc`**

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  -X POST "https://music.163.com/api/cloudsearch/pc" \
  -d "s=%E5%88%9D%E9%9F%B3%E3%83%9F%E3%82%AF&type=1&offset=0&limit=5&total=true"
```

HTTP 200，9056 字节，**明文 JSON**：

```json
{"result":{"songs":[{"no":1,"rt":"","copyright":1,"fee":8,"privilege":{"flag":261,"code":0,"dlLevel":"none","subp":1,"fl":0,"fee":0,"dl":0,"plLevel":"none","maxBrLevel":"lossless","rightSource":0,"maxbr":999000,"id":2722101498,"sp":7,"payed":0,"rscl":0,"st":-100,"chargeInfoList":[{"rate":128000,"chargeType":0},{"rate":192000,"chargeType":0},{"rate":320000,"chargeType":0},{"rate":999000,"chargeType":1}],"freeTrialPrivilege":{"userConsumable":false,"resConsumable":false,"cannotListenReason":1},"downloadMaxbr":999000,"downloadMaxBrLevel":"lossless","cp":1,"preSell":false,"playMaxBrLevel":"lossless","cs":false,"toast":false,"playMaxbr":999000,"flLevel":"none","pl":0},"mst":9,"pst":0,"pop":5.0,"d…
```

`songs[i]` 的字段全集（实测）：

```
['al', 'alia', 'ar', 'cd', 'cf', 'copyright', 'cp', 'djId', 'dt', 'fee', 'ftype', 'h', 'id', 'l', 'm',
 'mark', 'mst', 'mv', 'name', 'no', 'originCoverType', 'pop', 'privilege', 'pst', 'publishTime',
 'resourceState', 'rt', 'rtUrls', 'rtype', 's_id', 'single', 'sq', 'st', 't', 'v', 'version']
```

实测 5 条（关键词 初音ミク，注意返回的是缩写字段 `ar`/`al`，**不是** `artists`/`album`）：

```
3466386167 | 正義なんてないと嘆く (feat. 初音ミク) | PolyphonicBranch,初音ミク | fee 8 | 正義の証明
3441413458 | 99 (feat. 初音ミク)                   | アーリーバード研究所,初音ミク | fee 8 | 99 (feat. 初音ミク)
3466385417 | 命の賭け方 (feat. 初音ミク)             | iai,初音ミク | fee 8 | 命の賭け方 - 黒
26440351   | 蜘蛛糸モノポリー                        | sasakure.UK,初音ミク | fee 8 | トンデモ未来空奏図
32431066   | 神のまにまに                            | 初音ミク,鏡音リン,GUMI,れるりり | fee 0 | 聖槍爆裂ボーイ
```

JSON 路径：`result.songs[].id` / `.name` / `.ar[].name` / `.al.name` / `.dt`(毫秒) / `.fee` / `.privilege.*` / `.mv`
总数：`result.songCount`；分页 `result.hasMore`。

**Kotlin/OkHttp 复刻要点**
- `Request.Builder().url("https://music.163.com/api/cloudsearch/pc").post(FormBody)`，`addFormDataPart` 用 `FormBody` 会自动百分号编码，中文直接传原文即可（服务端按 UTF-8 解）。
- 必须设 `Header("Referer", "https://music.163.com/")`，否则返回体形状不稳定。
- `addHeader("User-Agent", <Android Chrome UA>)`。
- 解析用 `data class NSearchResp(val result: NSongResult)`，`NSongResult(val songs: List<NSong>, val songCount: Int, val hasMore: Boolean)`，`NSong(val id: Long, val name: String, val ar: List<NArtist>, val al: NAlbum, val dt: Long, val fee: Int, val privilege: NPrivilege?)`。字段名短，直接 `@SerializedName("ar")` 等。

### A2 歌曲详情

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  "https://music.163.com/api/song/detail?ids=%5B33894312%5D"
```

HTTP 200，2862 字节，明文。`ids` 必须 URL 编码成 `[id]`，多个：`%5B1%2C2%5D`。

```json
{"songs":[{"name":"情非得已 (童声版)","id":33894312,"position":1,"alias":[],"status":0,"fee":0,"copyrightId":0,"disc":"1","no":1,"artists":[{"name":"群星","id":122455,"picId":0,"img1v1Id":0,"briefDesc":"","picUrl":"https://p2.music.126.net/6y-UleORITEDbvrOLV0Q8A==/5639395138885805.jpg","img1v1Url":"https://p2.music.126.net/6y-UleORITEDbvrOLV0Q8A==/5639395138885805.jpg","albumSize":0,"alias":[],"trans":"","musicSize":0,"topicP…
```

**结论：可用。** 路径：`songs[0].id` / `.name` / `.artists[].name` / `.artists[].id` / `.album.name` / `.album.picUrl` / `.duration`(毫秒) / `.hMusic|mMusic|lMusic|bMusic.{br,size,dfsId}` / `.mvid`。注意这里用的是**全名** `artists`/`album`，和 A1 的缩写不同，两个接口不能共用 data class。

**Kotlin 要点**：GET，同样带 UA + Referer；`ids` 用 `URLEncoder.encode("[1,2]", "UTF-8")`（OkHttp 的 `HttpUrl.Builder.addQueryParameter` 会编码 `[` `]`，可直接用）。

### A3 播放地址

**写法一 `GET /api/song/enhance/player/url/v1`**，四个 level 全部实测，请求形状：

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  "https://music.163.com/api/song/enhance/player/url/v1?ids=%5B32431066%5D&level=exhigh&encodeType=mp3"
```

`level` = `standard` / `higher` / `exhigh` / `lossless` 四个，响应均为 HTTP 200 + **757 字节完全相同**：

```json
{"data":[{"id":32431066,"url":null,"br":0,"size":0,"md5":null,"code":404,"expi":1200,"type":null,"gain":0.0,"peak":null,"closedGain":0.0,"closedPeak":0.0,"fee":0,"uf":null,"payed":0,"flag":256,"canExtend":false,"freeTrialInfo":null,"level":null,"encodeType":null,"channelLayout":null,"freeTrialPrivilege":{"resConsumable":false,"userConsumable":false,"listenType":null,"cannotListenReason":1,"playReason":null,"freeLimitTagType":null},"freeTimeTrialPrivilege":{"resConsumable":false,"userConsumable":false,"type":0,"remainTime":0},"urlSource":0,"rightSource":0,"podcastCtrp":null,"effectTypes":null,"time":0,"message":null,"levelConfuse":null,"musicId":null,"accompany":null,"sr":0,"auEff":null,"immerseType":null,"vividType":null,"beatType":0}],"code":200}
```

关键：`url:null`、`code:404`、`flag:256`、`cannotListenReason:1`、`freeTrialInfo:null`（连试听片段都没有）。

**写法二 legacy `GET /api/song/enhance/player/url?ids=[id]&br=128000` 与 `&br=999000`**：同样 HTTP 200、同样 757 字节、同样 `url:null / code:404`，**跟 v1 没区别**。

**结论：不可用（匿名）。** 不带登录 cookie 时，标准/较高/极高/无损四档全部拿不到 url，返回 `url:null`；`freeTrialInfo` 也是 `null`（连 30s 试听都不给）。**必须带已登录的 `MUSIC_U` cookie**（登录后同一请求 `url` 字段才有值、`expi:1200` 表示链接 20 分钟过期）。

**Kotlin 要点**：Cookie 走 `CookieJar`，只对 `.music.163.com` 域带 `MUSIC_U`；`ids` 同样要 `[id]` 编码；`level` 建议先用 `exhigh`，拿到 404 就降级到 `standard`，仍然后退到 VIP 提示。响应里判断可用性看 `data[0].url != null`，不要看 `code`（外层永远是 200）。

### A4 歌词

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  "https://music.163.com/api/song/lyric?id=32431066&lv=-1&kv=-1&tv=-1"
```

HTTP 200，6741 字节，明文。顶层 key：`['code','klyric','lrc','lyricUser','qfy','sfy','sgc','tlyric','transUser']`。

```json
{"sgc":false,"sfy":false,"qfy":false,"transUser":{"id":1779482,"status":99,"demand":1,"userid":5998888,"nickname":"千与琥珀","uptime":1442528931653},"lyricUser":{"id":1779467,"status":99,"demand":0,"userid":66783268,"nickname":"两仪_shiki","uptime":1442528931653},"lrc":{"version":22,"lyric":"[00:00.00] 制作人 : れるりり\n[00:00.05] 作词 : れるりり\n[00:00.11] 作曲 : れるりり\n[00:00.16] 编曲 : れるりり\n[00:00.22]神のまにまに - 初音未来\n[00:05.00]\n[00:23.26]思い通りに いかないことだらけ\n[00:27.09]どうしようもなく 自己嫌悪\n[00:30.28]八百万の 痛みや悲しみから\n[00:33.75]逃げ込める場所を\n[00:35.89]探してる\n[00:37.29]いっそ 岩の隙間に引きこもって\n[00:40.75]月も太陽も無視して 眠ろう\n[00:44.46]生まれてきたことの 意味なんて\n[00:47.98]知らない 分かんないよ\n[00:51.53]でも そんな風に 思えるってこと\n[00:56.90]それは 君がもっともっと素敵に なれる力が\n[01:02.72]あ…
```

`tlyric`（中文翻译）**存在且有内容**：

```json
{"version": 13, "lyric": "[by:千与琥珀]\n[00:00.22]随神之侧 - 初音未来\n[00:23.26]诸事都不如心愿\n[00:27.09]自我厌恶得不行\n[00:30.28]众神皆具痛苦与悲楚\n[00:33.75]我为逃脱这些\n[00:35.89]而寻找场所\n[00:37.29]干脆躲进岩石缝里\n[00:40.75]无视太阳月亮大睡一场\n[00:44.46]我的诞生有何意义\n[00:47.98]我不知道也不知晓啊\n[00:51.53]但就是因为你能这样思考\n[00:56.90]才意味着你能拥有\n[01:02.72]能让你越来越强大的力…"}
```

`klyric` 存在但为空：`{"version": 0, "lyric": ""}` → 卡拉OK 逐字歌词本曲没有，**不要假设非空**。

**结论：可用，且不需要 cookie。**

**Kotlin 要点**：`lrc.lyric` 用 `\n` 分行、`[mm:ss.xx]` 时间戳，正则 `\[(\d{2}):(\d{2})\.(\d{2,3})\](.*)`；`tlyric.lyric` 可能整体为空串，按时间戳对齐合并；`lrc.lyric` 也可能是空串（纯音乐），要判空。

### A5 二维码登录第一步

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  "https://music.163.com/api/login/qrcode/unikey?type=1"
```

HTTP 200：

```json
{"code":200,"unikey":"384b2535-c24c-4b09-91f5-b1fb969c8876"}
```

**结论：可用，无需 cookie。** `unikey` 是标准 UUID。
二维码图片：`https://music.163.com/login?codekey=<unikey>`（返回 PNG）。
轮询：`GET /api/login/qrcode/client/login?key=<unikey>&type=1`，返回 `code`：800=过期，801=等待扫码，802=待确认，803=成功（成功后 Set-Cookie 里带 `MUSIC_U`）。
（本次未轮询，避免触发真实登录流程；800/801/802/803 码值来自公开文档，未实测。）

### A6 账号信息（未登录形状）

```
curl.exe -s -A "<Android UA>" -H "Referer: https://music.163.com/" \
  "https://music.163.com/api/nuser/account/get"
```

HTTP 200：

```json
{"code":200,"account":null,"profile":null}
```

**结论：接口可用**，未登录时 `account` 与 `profile` 都是 `null`、外层 `code` 仍是 200 —— 所以**判断登录态必须看 `account == null`，不能看 `code`**。登录后 `profile.userId` / `profile.nickname` / `profile.avatarUrl`。

### A7 手机验证码

三种写法实测：

```
1) POST /api/sms/captcha/sent?cell=13800000000&ctcode=86     （query 带参）
2) POST /api/sms/captcha/sent  -d "cell=13800000000&ctcode=86" （form body）
3) GET  /api/sms/captcha/sent?cell=13800000000&ctcode=86
```

三者响应完全一致，HTTP 200：

```json
{"msg":"参数错误","code":400}
```

**结论：旧接口路径存在（不是 404），但匿名调用一律 `参数错误/400`。** 真正可用的发送路径是加密的 `/weapi/sms/captcha/sent`（需 weapi 的 AES+RSA 双层加密 + `csrf_token`），本次未实现。**Android 端建议直接砍掉短信登录，只保留 A5 二维码登录。**（本次仅确认接口存在与报错形状，未真正发送短信，未涉及任何个人号码。）

---

## B Bilibili

### B1 导航 / WBI 密钥

```
curl.exe -s -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" \
  "https://api.bilibili.com/x/web-interface/nav"
```

HTTP 200，259 字节：

```json
{"code":-101,"message":"账号未登录","ttl":1,"data":{"isLogin":false,"wbi_img":{"img_url":"https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png","sub_url":"https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"},"ip_region":"HK"}}
```

**结论：可用，即使未登录也返回 wbi_img。** 外层 `code=-101` 只是「未登录」，不是错误，**不要因为 -101 就认为失败**。

- `img_key` = `img_url` 去掉目录和 `.png` → `7cd084941338484aae1ad9425b84077c`
- `sub_key` = `sub_url` 去掉目录和 `.png` → `4932caff0ff746eab6f01bf08b70ac45`
- `mixin_key`（按下方脚本算）= `ea1db124af3c7062474693fa704f4ff8`

键会变（每天/每期不同），**必须运行时拉、不要把 key 写死**。

### B2 搜索

**写法一（成功）：`GET /x/web-interface/wbi/search/type`，无签名、无 cookie**

```
curl.exe -s -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" \
  "https://api.bilibili.com/x/web-interface/wbi/search/type?search_type=video&keyword=%E5%88%9D%E9%9F%B3&page=1"
```

HTTP 200，连续 3 次调用全部成功：

```json
{"code":0,"message":"OK","ttl":1,"data":{"seid":"16291283955296837766","page":1,"pagesize":20,"numResults":1000,"numPages":50,"suggest_keyword":"","rqt_type":"search","exp_list":{"100010":true,"5500":true,"6699":true},"is_hit_web_inf":false,"egg_hit":0,"result":[{"type":"video","id":117772885494782,"author":"hiroki_official","mid":3745035843537735,"typeid":"193","typename":"MV","arcurl":"http://ww…
```

`result[0]` 实测字段（节选）：语义化字段 `bvid / aid / title / author / mid / pic / duration / play / pubdate / description / like / favorites / danmaku / tag / tags / uface / upic`，同时还有一套旧字段 `id / uname / arcurl / cover / url`。实测值：

```
result[0].bvid      = BV1E5yAziETL
result[0].aid       = 117772885494782
result[0].title     = 【官方投稿】重新选择！（リトライ！） / <em class="keyword">初音ミク</em>・重音テト【中文版】
result[0].author    = hiroki_official
result[0].mid       = 3745035843537735
result[0].pic       = //i1.hdslb.com/bfs/archive/d971ad251eadfb56360c116d930374a07f82be5e.jpg
result[0].duration  = 1:14          ← 字符串 "M:SS"，不是秒数！
result[0].pubdate   = 1797076800
result[0].play      = 21660
```

**写法二（无 cookie 时失败）：`GET /x/web-interface/search/type`**

HTTP **412**，返回**风控 HTML 页**（不是 JSON）：

```html
<!DOCTYPE html>
<html lang="zh-cn">

<head>
    <meta http-equiv="Access-Control-Allow-Origin" content="*" />
    <meta http-equiv="Page-Enter" content="blendTrans(Duration=0.5)" />
    <meta http-equiv="Page-Exit" content="blendTrans(Duration=0.5)" />
    <meta http-equiv="Content-Type" content="text/html; charset=utf-8" />
    <meta name="viewport" content="width=device-width, user-scalable=no, initial-scal…
```

**写法三（成功）：先取首页 cookie，再带 cookie 重试上面两个接口**

```
curl.exe -s -c cookies.txt -A "<Chrome UA>" "https://www.bilibili.com/"     # HTTP 302，写入 buvid3 + b_nut
curl.exe -s -b cookies.txt -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" "<上面任一 URL>"
```

拿到的 cookie：`buvid3 = 78F68AAF-4168-3793-9EDD-A976D013648E86938infoc`、`b_nut = 1797150386`（domain 均为 `.bilibili.com`）。
带 cookie 后：**两个搜索接口都 HTTP 200 + `code:0` + 20 条结果**，`data.seid` 变化、其余结构一致。

**结论：带 `buvid3` cookie 后哪个搜索接口都能用**（`wbi/search/type` 和 `search/type` 实测均 200）。
额外发现：给一个**完全错误的 `w_rid`**（`...&w_rid=0000000000000000000000000000dead`）请求 `wbi/search/type`，**依然 `code:0` 返回 20 条** —— 说明服务端当前并未强校验 `w_rid`。但风控策略随时会收紧，**Android 端按签名实现更稳**。

结果字段 JSON 路径：`data.result[]`，每条：`bvid` / `aid` / `title`（**含 `<em class="keyword">…</em>` HTML 标签，必须清理**）/ `author` / `mid` / `pic`（**`//` 开头，要补 `https:`**）/ `duration`（`"1:14"` 字符串，要自己解析成秒）/ `play` / `pubdate`（秒级时间戳）/ `description`。

**Kotlin/OkHttp 要点**
- 先 `GET https://www.bilibili.com/` 让 `CookieJar` 收到 `buvid3`（下方 `Set-Cookie` 的 `Domain=.bilibili.com`，所以 `api.bilibili.com` 会自动带上）。首次冷启动没这个 cookie 时，`api.bilibili.com` 的接口**随时可能 412**。
- 412 的响应体是 HTML，解析前先判 `response.code == 412` 或 `Content-Type`，别直接丢给 Gson（会炸）。
- `title` 清洗：`Regex("<[^>]+>").replace(title, "")`，顺手做 `&amp;` 等实体反转义。
- `pic`：`if (p.startsWith("//")) "https:$p" else p`。
- `HttpUrl.Builder` 会自动编码中文 keyword，不用手动 `%E5%88%9D%E9%9F%B3`。

#### 可复现的 WBI 签名脚本（全文，实测通过）

存放位置：[wbi.py](<D:/media-fetch-android/docs/wbi.py>)

```python
# -*- coding: utf-8 -*-
"""Bilibili WBI 签名可复现脚本: python wbi.py "初音" 1"""
import hashlib
import io
import json
import sys
import time
import urllib.parse
import urllib.request

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
REFERER = "https://www.bilibili.com/"

# 公开常量: 64 项乱序表
MIXIN_KEY_ENC_TAB = [
    46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49,
    33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40,
    61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11,
    36, 20, 34, 44, 52,
]


def fetch(url, cookie=None):
    req = urllib.request.Request(url)
    req.add_header('User-Agent', UA)
    req.add_header('Referer', REFERER)
    if cookie:
        req.add_header('Cookie', cookie)
    with urllib.request.urlopen(req, timeout=20) as r:
        return json.loads(r.read().decode('utf-8', 'replace'))


def get_wbi_keys(cookie=None):
    """nav 接口未登录也返回 wbi_img, 从 url 里截出文件名即 key"""
    nav = fetch('https://api.bilibili.com/x/web-interface/nav', cookie)
    img_url = nav['data']['wbi_img']['img_url']
    sub_url = nav['data']['wbi_img']['sub_url']
    img_key = img_url.rsplit('/', 1)[1].split('.')[0]
    sub_key = sub_url.rsplit('/', 1)[1].split('.')[0]
    return img_key, sub_key


def get_mixin_key(img_key, sub_key):
    raw = img_key + sub_key
    return ''.join(raw[i] for i in MIXIN_KEY_ENC_TAB)[:32]


def enc_wbi(params, mixin_key):
    params = dict(params)
    params['wts'] = int(time.time())
    # 按 key 排序
    params = dict(sorted(params.items()))
    # value 过滤 !'()* 字符
    params = {k: ''.join(c for c in str(v) if c not in "!'()*") for k, v in params.items()}
    query = urllib.parse.urlencode(params)
    w_rid = hashlib.md5((query + mixin_key).encode()).hexdigest()
    return query + '&w_rid=' + w_rid


if __name__ == '__main__':
    kw = sys.argv[1] if len(sys.argv) > 1 else '初音'
    page = int(sys.argv[2]) if len(sys.argv) > 2 else 1
    img_key, sub_key = get_wbi_keys()
    mixin_key = get_mixin_key(img_key, sub_key)
    print('img_key   =', img_key)
    print('sub_key   =', sub_key)
    print('mixin_key =', mixin_key)
    q = enc_wbi({'search_type': 'video', 'keyword': kw, 'page': page}, mixin_key)
    url = 'https://api.bilibili.com/x/web-interface/wbi/search/type?' + q
    print('SIGNED_URL=', url)
    d = fetch(url)
    print('code =', d['code'], '| message =', d['message'])
    res = (d.get('data') or {}).get('result') or []
    print('result count =', len(res))
    if res:
        x = res[0]
        for k in ('bvid', 'aid', 'title', 'author', 'mid', 'pic', 'duration', 'play', 'pubdate'):
            print('  %s = %s' % (k, str(x.get(k))[:110]))
```

实测输出（`python wbi.py "初音" 1`）：

```
img_key   = 7cd084941338484aae1ad9425b84077c
sub_key   = 4932caff0ff746eab6f01bf08b70ac45
mixin_key = ea1db124af3c7062474693fa704f4ff8
SIGNED_URL= https://api.bilibili.com/x/web-interface/wbi/search/type?keyword=%E5%88%9D%E9%9F%B3&page=1&search_type=video&wts=1797150466&w_rid=1221bd1bca0551de5a882b1891c20f64
code = 0 | message = OK
result count = 20
  bvid = BV1E5yAziETL
  aid = 117772885494782
  title = 【官方投稿】重新选择！（リトライ！） / <em class="keyword">初音ミク</em>・重音テト【中文版】
  author = hiroki_official
  mid = 3745035843537735
  pic = //i1.hdslb.com/bfs/archive/d971ad251eadfb56360c116d930374a07f82be5e.jpg
  duration = 1:14
  play = 21683
  pubdate = 1797076800
```

**Kotlin 移植要点**
1. `GET /x/web-interface/nav` 取 `wbi_img.img_url`/`sub_url`，各自 `substringAfterLast('/').substringBefore('.')` 得到 `imgKey`/`subKey`；**缓存到当天**（建议按自然日失效）。
2. `(imgKey + subKey)` 拼成 64 字符，按 `MIXIN_KEY_ENC_TAB` 逐位取，`take(32)`。
3. 业务参数 `TreeMap` 排序（或 `sortedBy { it.first }`，注意是**按 key 的字典序**），`wts` = `System.currentTimeMillis()/1000`（秒）。
4. value 里删掉 `!` `'` `(` `)` `*` 五个字符（**只删 value，key 不动**）。
5. `URLEncoder` 拼 query（注意 OkHttp 的 `addQueryParameter` 会自己编码，**要先拼好完整 query 再算 md5**，不能先算再让 OkHttp 编码，否则 `%` 会二次转义导致签名不一致。稳妥做法：自己拼 query 字符串 + `url("...?$query&w_rid=$w_rid")`）。
6. `md5(query + mixinKey)` 小写 hex → `w_rid`，拼在 query 末尾（**顺序无所谓，但必须包含在 query 里**）。

### B3 视频信息

```
curl.exe -s -b cookies.txt -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" \
  "https://api.bilibili.com/x/web-interface/view?bvid=BV1E5yAziETL"
```

**不带 cookie → HTTP 412**（风控 HTML，3400 字节，和 B2b 一样）。
**带 `buvid3` cookie → HTTP 200，明文，code 0**：

```json
{"code":0,"message":"OK","ttl":1,"data":{"bvid":"BV1E5yAziETL","aid":117772885494782,"videos":1,"tid":193,"tid_v2":2022,"tname":"","tname_v2":"","copyright":3,"pic":"http://i2.hdslb.com/bfs/archive/d971ad251eadfb56360c116d930374a07f82be5e.jpg","title":"【官方投稿】重新选择！（リトライ！） / 初音ミク・重音テト【中文版】","pubdate":1797076800,"ctime":1797071914,"desc":"▶︎Credit◀︎\nvocal / 初音ミク・重音テト\nmusic,lyrics,movie / hiroki.\nillustration / *雪愛*…
```

实测关键字段：

```
data.cid        = 44392254569        （= data.pages[0].cid，单 P 视频时两者相同）
data.pages      = list(1)            → pages[0].cid = 44392254569, pages[0].page = 1
data.duration   = 74                 秒
data.dimension  = {width:1920, height:1080, rotate:0}
data.videos     = 1                  P 数
data.owner      = {mid:3745035843537735, name:"hiroki_official", face:...}
data.stat       = {view:21660, danmaku:100, like:3371, coin:953, favorite:1688, ...}
data.rights.download = 1
data.subtitle.list = list(0)         本片无字幕
```

**结论：可用，但必须带 `buvid3` cookie。**

**Kotlin 要点**：`cid` 取 `data.pages[0].cid`（多 P 时遍历 `pages` 逐个取 `cid` 才能拿全），不要只信 `data.cid`。

### B4 单文件 MP4 播放地址（关键）

**主路径：`platform=html5` + `fnval=1`**

```
curl.exe -s -b cookies.txt -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" \
  "https://api.bilibili.com/x/player/playurl?bvid=BV1E5yAziETL&cid=44392254569&qn=80&fnval=1&fnver=0&fourk=1&platform=html5&high_quality=1"
```

HTTP 200，1589 字节，`durl` 存在：

```json
{"code":0,"message":"OK","ttl":1,"data":{"from":"local","result":"suee","message":"","quality":64,"format":"mp4720","timelength":73002,"accept_format":"mp4720,mp4","accept_description":["高清 720P","流畅 360P"],"accept_quality":[64,16],"video_codecid":7,"seek_param":"start","seek_type":"offset","durl":[…
```

实测摘要：

```
code=0 | quality=64 | format=mp4720 | timelength=73002 | video_codecid=7
durl 数组长度 = 1
durl[0].order=1  size=17327902  length=73002
durl[0].url = https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/69/45/44392254569/44392254569-1-192.mp4?e=ig8euxZM2rNcNbNz7zdVhwdlhbhahwdVhoNv…
accept_quality = [64, 16]      accept_description = ["高清 720P","流畅 360P"]
```

**`qn=80`（1080P）在未登录下被降级为 `quality=64`（720P）** —— 未登录清晰度上限 720P，这是正常降级不是失败。

**对照一：`platform=pc&qn=64`**

```
...&qn=64&fnval=1&fnver=0&fourk=1&platform=pc&high_quality=1
→ code=0, quality=64, format=mp4720, durl 长度 1, size=17327902
  durl[0].url = https://upos-hz-mirrorakam.akamaized.net/upgcxcode/69/45/44392254569/44392254569-1-192.mp4?e=ig8euxZM2rNcNbdlhoNvNC8BqJIzNbfqXB…
```

`format` 与 `quality` 完全一致，只是 CDN 域名不同（`upos-sz-mirrorcosov.bilivideo.com` vs `upos-hz-mirrorakam.akamaized.net`）。**`platform=html5` 是更保险的选择**（专门给 H5 播的单文件 MP4 通道）。

**对照二：`fnval=16`（DASH），只为确认字段**

```
...&qn=80&fnval=16&fnver=0&fourk=1
→ code=0, quality=64, format=flv720, accept_quality=[112,80,64,32,16]
  dash.duration=74, dash.video 长度 4, dash.audio 长度 3
  dash.video[0].id=32  baseUrl=https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/69/45/44392254569/44392254569-1-30032.m4s?e=ig8euxZM2rNcNbdlhoNvNC8BqJIzNbfqXB…
  dash.video[1].id=32  baseUrl=…/44392254569-1-30033.m4s            （同分辨率第二路编码）
  dash.video[2].id=16  baseUrl=https://upos-hz-mirrorakam.akamaized.net/…/44392254569-1-30011.m4s
  dash.audio[0].id=30232 baseUrl=…/44392254569-1-30232.m4s
  dash.video[0] keys = ['SegmentBase','backupUrl','backup_url','bandwidth','baseUrl','base_url','codecid','codecs','frameRate','frame_rate','height','id','mimeType','mime_type','sar','segment_base','startWithSap','start_with_sap','width']
```

`dash.video[0].baseUrl` **存在**（另有等价的 `base_url` 和 `backupUrl`/`backup_url` 备用域名）。
但 `fnval=16` **没有 `durl`**，输出是音视频分离的 `.m4s`，Android 要自己 mux —— 所以**只有 `fnval=1` 才是单文件 MP4**。

**直链下载实测（本条最关键）**

```
curl.exe -s -m 40 -r 0-1048575 -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" -o test.bin "<durl[0].url>"
→ HTTP 206  SIZE 1048576  Content-Type: video/mp4
```

Python 读文件头：

```
test.bin 大小 = 1048576
前 16 字节 HEX = 000000206674797069736f6d00000200
offset 4-8 字节 = b'ftyp'      ← ISO BMFF 盒子，确认是合法 MP4
```

referer 对照实验（同一 URL 三条并发）：

| 请求头 | 结果 |
|---|---|
| `Referer: https://www.bilibili.com/` | 206，1048576 字节 |
| `Referer: https://www.bilibili.com/video/BV1E5yAziETL` | 206，1048576 字节 |
| 完全不带 Referer | 206，1048576 字节 |

**结论：B 站单文件 MP4 直链完全可行。** `data.durl[0].url` 可直接 Range 下载，`206 Partial Content` + `ftyp` 头验证通过。当前 CDN 未强制校验 Referer（三种都通），但 `Referer: https://www.bilibili.com/` 必须照带 —— 部分镜像域会 403。

**Kotlin/OkHttp 要点**
- `durl[0].url` 里带 `e=` 过期签名和 `deadline=`，**有效期很短（通常 1–2 小时）**，拿到后立刻下载，不要缓存 URL 到下次启动。
- OkHttp 默认支持 Range：`Request.Builder().header("Range","bytes=0-")`；或直接全量 GET 流式写文件。
- 只需 `Referer`，**不需要 cookie**（实测 playurl 与 CDN 请求都不带 cookie 也成功）。
- `quality` 判断：`accept_quality[0]` 是当前可用的最高档；未登录最高 64（720P）。
- `fnval=1` 得 `durl`（单文件，优先）；`fnval=16` 得 `dash`（分离流，需要 mux）；两个都试、优先 `durl`。
- `platform=html5` 时**不要**同时用 `fnval` 的 DASH 值，`fnval=1` 配 `fourk=1&high_quality=1` 即可。

### B5 二维码登录第一步

```
curl.exe -s -b cookies.txt -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" \
  "https://passport.bilibili.com/x/passport-login/web/qrcode/generate"
```

HTTP 200，245 字节：

```json
{"code":0,"message":"OK","ttl":1,"data":{"url":"https://account.bilibili.com/h5/account-h5/auth/scan-web?navhide=1\u0026callback=close\u0026qrcode_key=e54774737a4290ed0779a6d7b751b90b\u0026from=","qrcode_key":"e54774737a4290ed0779a6d7b751b90b"}}
```

**结论：可用。** 用 `data.url` 生成二维码（B 站站内的 `/x/passport-login/web/qrcode/generate` 同样只返回这两个字符串），`qrcode_key` 用于轮询。JSON 里的 `\u0026` 就是 `&`，标准解析器会自动还原。

### B6 轮询

```
curl.exe -s -b cookies.txt -A "<Chrome UA>" -H "Referer: https://www.bilibili.com/" \
  "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=e54774737a4290ed0779a6d7b751b90b&source=main-fe-header"
```

HTTP 200：

```json
{"code":0,"message":"OK","ttl":1,"data":{"url":"","refresh_token":"","timestamp":0,"code":86101,"message":"未扫码"}}
```

**结论：可用。** 注意**两层 `code`**：外层 `code:0` 表示「请求本身成功」，真正的状态在 **`data.code`**：

| `data.code` | 含义 | `data.url` |
|---|---|---|
| 86101 | 未扫码 | 空 |
| 86090 | 已扫码待确认 | 空 |
| 86038 | 二维码已过期 | 空 |
| 0 | 登录成功 | 携带 `SESSDATA` 等参数的跳转 URL（需从里面取 cookie） |

（本次只调用一次，拿到 `86101 未扫码`，未扫码登录。）

---

## C 结论：推荐接口与降级链

### 网易云

| 功能 | 首选 | 降级链 | 必须 cookie |
|---|---|---|---|
| 搜索 | `POST /api/cloudsearch/pc`（明文，实测 ✅） | → `POST /api/search/get/web` / `GET /api/search/get/web` 均已返回**加密 hex**，不可作降级 | 否 |
| 歌曲详情 | `GET /api/song/detail?ids=[…]`（明文 ✅） | 无（云搜索返回里已含 `al`/`ar`，够用） | 否 |
| 播放地址 | `GET /api/song/enhance/player/url/v1?level=exhigh&encodeType=mp3` | → `level=standard` → `level=higher` → legacy `/api/song/enhance/player/url?br=128000`。**但匿名下全部 `url:null`** | **是（`MUSIC_U`）** |
| 歌词 | `GET /api/song/lyric?id=&lv=-1&kv=-1&tv=-1`（✅） | 无 | 否 |
| 扫码登录 | `GET /api/login/qrcode/unikey?type=1` → 展示 `https://music.163.com/login?codekey=<unikey>` → 轮询 `/api/login/qrcode/client/login?key=&type=1`（代码 800/801/802/803） | 无 | 否（成功后拿 `MUSIC_U`） |
| 登录态校验 | `GET /api/nuser/account/get`，判 `account != null` | 无 | 否 |
| 短信验证码 | **不实现**。`/api/sms/captcha/sent` 三种写法全部 `{"msg":"参数错误","code":400}`，可用的 `/weapi` 路径需 AES+RSA 加密 | 无 | — |

网易云整体结论：**搜索 / 详情 / 歌词 / 二维码登录全部无需 cookie；播放地址现在必须登录**（匿名连免费歌都返回 `url:null, code:404, flag:256, cannotListenReason:1`，连试听片段都不给）。所以 Android 端的正确顺序是「先扫码登录 → 再取播放地址」，把 `MUSIC_U` 存进 `CookieJar`。

### Bilibili

| 功能 | 首选 | 降级链 | 必须 cookie |
|---|---|---|---|
| 搜索 | `GET /x/web-interface/wbi/search/type`（**带 `buvid3`** 最稳；实测无 cookie 无签名也能成功 3/3） | → 同接口**带 WBI 签名**（`w_rid`，脚本见 B2）→ 仍不过则加 cookie 重试 → 最后才用 `/x/web-interface/search/type`（无 cookie 必 412） | 推荐（`buvid3`）；签名可选但建议 |
| 视频信息 | `GET /x/web-interface/view?bvid=` | → `?aid=` | **是（`buvid3`）**，无 cookie 实测 412 |
| 单文件 MP4 | `GET /x/player/playurl?...&fnval=1&platform=html5&fourk=1&high_quality=1` → `data.durl[0].url` | → `platform=pc&qn=64&fnval=1` → `fnval=16` 取 `dash.video[0].baseUrl`+`dash.audio[0].baseUrl` 自行 mux | **否**（实测无 cookie 也能拿到 durl） |
| WBI 密钥 | `GET /x/web-interface/nav`（`code:-101` 也算成功） | 无 | 否 |
| 扫码登录 | `GET https://passport.bilibili.com/x/passport-login/web/qrcode/generate` | 无 | 否 |
| 轮询登录态 | `GET …/qrcode/poll?qrcode_key=`，看 **`data.code`** | 无 | 否 |

### 三条最容易踩的坑（给写 Android 的人）

1. **412 不是 JSON**：B 站风控返回的是 HTML 页面（`HTTP 412`）。所有 `api.bilibili.com` 请求都必须先判状态码，只在 200 时才交给 Gson，否则会抛 `JsonSyntaxException`。冷启动第一件事是 `GET https://www.bilibili.com/` 收 `buvid3`，能显著降低 412 概率。
2. **B 站搜索的 `duration` 是 `"1:14"` 字符串、`title` 带 `<em class="keyword">` 标签、`pic` 是 `//` 开头**，三处都要在解析层清洗。
3. **网易云的 `code:200` 不代表业务成功**：`/api/nuser/account/get` 未登录也返回 `code:200`，播放地址接口也永远用外层 `code:200` 包着 `data[0].url=null`。判断成功一律看**业务字段**（`account != null`、`data[0].url != null`），不看 `code`。

### 冷启动到播放的最短路径（推荐实现）

**网易云**：`unikey` → 展示二维码 → 轮询 `client/login` 拿到 `MUSIC_U` 存 CookieJar → `cloudsearch/pc` 搜索 → `song/detail`（可选）→ `player/url/v1?level=exhigh` 取直链 → `song/lyric` 拉词。

**Bilibili**：`GET https://www.bilibili.com/` 收 `buvid3` → `nav` 取 wbi key（缓存当天）→ `wbi/search/type`（带签名 + cookie）拿到 `bvid` → `view?bvid=` 取 `cid` → `playurl?fnval=1&platform=html5` 取 `durl[0].url` → 立刻带 `Referer: https://www.bilibili.com/` Range 下载。
