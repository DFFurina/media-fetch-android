# 从 APK 的二进制 AndroidManifest.xml 里读出 package / minSdkVersion / targetSdkVersion
import struct, sys, zipfile

apk = sys.argv[1]
d = zipfile.ZipFile(apk).read("AndroidManifest.xml")

assert struct.unpack_from("<H", d, 0)[0] == 0x0003, "not a binary XML"

strings = []
# 遍历 chunk 找 string pool
off = 8
while off < len(d):
    ctype, hsize, csize = struct.unpack_from("<HHI", d, off)
    if csize == 0:
        break
    if ctype == 0x0001:  # string pool
        scount, styleCount, flags, sstart = struct.unpack_from("<IIII", d, off + 8)
        utf8 = (flags & (1 << 8)) != 0
        offs = struct.unpack_from("<%dI" % scount, d, off + 28)
        for o in offs:
            p = off + sstart + o
            if utf8:
                n = d[p]
                if n & 0x80:
                    n = ((n & 0x7F) << 8) | d[p + 1]
                    p += 1
                # 长度前缀本身也可能占 2 字节，这里保守取后面的字节数
                n2 = d[p + 1] if (n & 0x80) == 0 else 0
                ln = d[p]
                q = p + 1
                if ln & 0x80:
                    ln = ((ln & 0x7F) << 8) | d[q]
                    q += 1
                strings.append(d[q:q + ln].decode("utf-8", "replace"))
            else:
                ln = struct.unpack_from("<H", d, p)[0]
                strings.append(d[p + 2:p + 2 + ln * 2].decode("utf-16-le", "replace"))
        break
    off += csize

def s(i):
    return strings[i] if 0 <= i < len(strings) else "<%d>" % i

result = {}
off = 8
while off < len(d):
    ctype, hsize, csize = struct.unpack_from("<HHI", d, off)
    if csize == 0:
        break
    if ctype == 0x0102:  # START_TAG
        name = s(struct.unpack_from("<I", d, off + 20)[0])
        attrCount = struct.unpack_from("<H", d, off + 28)[0]
        # 属性从 off+hsize 开始，每个 20 字节
        p = off + hsize
        for _ in range(attrCount):
            ans, aname, araw = struct.unpack_from("<III", d, p)
            dtype = d[p + 15]
            data = struct.unpack_from("<I", d, p + 16)[0]
            nm = s(aname)
            if name == "manifest":
                if nm == "package" and araw != 0xFFFFFFFF:
                    result["package"] = s(araw)
                elif nm == "versionCode":
                    result["versionCode"] = data
                elif nm == "versionName" and araw != 0xFFFFFFFF:
                    result["versionName"] = s(araw)
            if name == "uses-sdk":
                if nm == "minSdkVersion":
                    result["minSdkVersion"] = data
                elif nm == "targetSdkVersion":
                    result["targetSdkVersion"] = data
            p += 20
    off += csize

for k in ("package", "versionCode", "versionName", "minSdkVersion", "targetSdkVersion"):
    print("%-16s = %s" % (k, result.get(k, "<not found>")))
