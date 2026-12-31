# -*- coding: utf-8 -*-
"""Python bridge for jmmochi.

Only manga acquisition lives here: jmcomic is called from Kotlin for search,
album/photo metadata, cover images and decoded page images. Everything else
(UI, settings, downloads orchestration, updating the jmcomic wheel) is Kotlin.
"""

import json
import os
import shutil
import sys
import threading
import time
import traceback

_LOCK = threading.RLock()
_IMPORT_LOCK = threading.RLock()
_TLS = threading.local()

_state = {
    "site_dir": None,
    "cache_dir": None,
    "download_dir": None,
    "generation": 0,
}

_album_cache = {}
_photo_cache = {}

_jmcomic = None


# ---------------------------------------------------------------------------
# loading / client management
# ---------------------------------------------------------------------------

def _log(msg):
    try:
        print("[jm_bridge] " + str(msg), flush=True)
    except Exception:
        pass


def _remove_module_path(path):
    if path:
        while path in sys.path:
            sys.path.remove(path)


def _android_decode_to_png(data):
    """Decode image bytes with Android BitmapFactory (handles WebP) to a temp PNG."""
    import tempfile
    from java import jclass

    tmpdir = tempfile.mkdtemp(prefix="jm_img_")
    raw_path = os.path.join(tmpdir, "raw.bin")
    png_path = os.path.join(tmpdir, "decoded.png")
    with open(raw_path, "wb") as f:
        f.write(data)
    bitmap = None
    out = None
    success = False
    try:
        bitmap = jclass("android.graphics.BitmapFactory").decodeFile(raw_path)
        if bitmap is None:
            raise ValueError("Android BitmapFactory 无法识别图片数据")
        out = jclass("java.io.FileOutputStream")(png_path)
        fmt = jclass("android.graphics.Bitmap$CompressFormat").PNG
        ok = bitmap.compress(fmt, 100, out)
        out.flush()
        if not ok or not os.path.isfile(png_path) or os.path.getsize(png_path) <= 0:
            raise RuntimeError("Android Bitmap 转码 PNG 失败")
        success = True
        return tmpdir, png_path
    finally:
        try:
            if out is not None:
                out.close()
        except Exception:
            pass
        try:
            if bitmap is not None:
                bitmap.recycle()
        except Exception:
            pass
        if not success:
            shutil.rmtree(tmpdir, ignore_errors=True)


def _patch_image_tool():
    """Let jmcomic decode WebP/other formats that Chaquopy's Pillow wheel lacks."""
    try:
        from jmcomic import jm_toolkit
        tool = jm_toolkit.JmImageTool
    except Exception:
        return
    if getattr(tool, "_jm_bridge_android_patch", False):
        return
    original = tool.open_image

    @classmethod
    def open_image(cls, fp):
        try:
            return original(fp)
        except Exception:
            data = None
            if isinstance(fp, (bytes, bytearray)):
                data = bytes(fp)
            elif isinstance(fp, str):
                if os.path.isfile(fp):
                    with open(fp, "rb") as f:
                        data = f.read()
            elif hasattr(fp, "getvalue"):
                try:
                    data = fp.getvalue()
                except Exception:
                    data = None
            if not data:
                raise
            tmpdir, png_path = _android_decode_to_png(data)
            try:
                from PIL import Image
                with Image.open(png_path) as img:
                    return img.copy()
            finally:
                shutil.rmtree(tmpdir, ignore_errors=True)

    tool.open_image = open_image
    tool._jm_bridge_android_patch = True


def _import_jmcomic():
    global _jmcomic
    with _IMPORT_LOCK:
        if _jmcomic is not None:
            return _jmcomic
        import jmcomic as module
        _jmcomic = module
        _patch_image_tool()
        return module


def _reload_jmcomic():
    global _jmcomic
    with _IMPORT_LOCK:
        for name in list(sys.modules.keys()):
            if name == "jmcomic" or name.startswith("jmcomic.") or name == "common" or name.startswith("common."):
                sys.modules.pop(name, None)
        _jmcomic = None
        _album_cache.clear()
        _photo_cache.clear()
        _state["generation"] += 1
        return _import_jmcomic()


def _apply_site_dir(site_dir):
    old = _state.get("site_dir")
    if old and old != site_dir:
        _remove_module_path(old)
    _state["site_dir"] = site_dir or None
    if site_dir:
        os.makedirs(site_dir, exist_ok=True)
        if site_dir in sys.path:
            sys.path.remove(site_dir)
        sys.path.insert(0, site_dir)


def _new_client():
    jmcomic = _import_jmcomic()
    option = jmcomic.JmOption.construct({
        "log": False,
        "client": {
            "impl": "api",
            "cache": None,
            "retry_times": 3,
            "postman": {
                "type": "requests",
                "meta_data": {},
            },
        },
    })
    return option.build_jm_client()


def _client():
    _import_jmcomic()
    client = getattr(_TLS, "client", None)
    if client is None or getattr(_TLS, "generation", -1) != _state["generation"]:
        client = _new_client()
        _TLS.client = client
        _TLS.generation = _state["generation"]
    return client


def _error(e):
    return {
        "ok": False,
        "error": str(e) or e.__class__.__name__,
        "type": e.__class__.__name__,
    }


def _ok(data):
    return {"ok": True, "data": data}


def _run(fn):
    try:
        return json.dumps(_ok(fn()), ensure_ascii=False)
    except BaseException as e:  # jmcomic raises plain Exceptions mostly
        _log(traceback.format_exc())
        return json.dumps(_error(e), ensure_ascii=False)


# ---------------------------------------------------------------------------
# lifecycle
# ---------------------------------------------------------------------------

def init(site_dir, cache_dir, download_dir):
    def body():
        _apply_site_dir(site_dir or None)
        _state["cache_dir"] = cache_dir
        _state["download_dir"] = download_dir
        for d in (cache_dir, download_dir):
            if d:
                os.makedirs(d, exist_ok=True)
        jmcomic = _import_jmcomic()
        return {
            "version": getattr(jmcomic, "__version__", "unknown"),
            "file": getattr(jmcomic, "__file__", ""),
        }
    return _run(body)


def reload(site_dir):
    def body():
        _apply_site_dir(site_dir or None)
        jmcomic = _reload_jmcomic()
        _TLS.client = None
        return {
            "version": getattr(jmcomic, "__version__", "unknown"),
            "file": getattr(jmcomic, "__file__", ""),
        }
    return _run(body)


def version():
    def body():
        jmcomic = _import_jmcomic()
        return {
            "version": getattr(jmcomic, "__version__", "unknown"),
            "file": getattr(jmcomic, "__file__", ""),
        }
    return _run(body)


# ---------------------------------------------------------------------------
# helpers
# ---------------------------------------------------------------------------

def _safe_id(value):
    return "".join(ch for ch in str(value) if ch.isalnum() or ch in "-_")


def _text(value):
    if value is None:
        return ""
    return str(value)


def _category_title(value):
    if isinstance(value, dict):
        return _text(value.get("title") or value.get("name") or "")
    return _text(value)


def _search_item(aid, ainfo):
    ainfo = ainfo or {}
    date = _text(ainfo.get("adddate"))
    if not date:
        try:
            date = time.strftime("%Y-%m-%d", time.localtime(int(ainfo.get("update_at"))))
        except Exception:
            date = ""
    return {
        "id": _text(aid),
        "title": _text(ainfo.get("name")),
        "author": _text(ainfo.get("author")),
        "description": _text(ainfo.get("description")),
        "category": _category_title(ainfo.get("category")),
        "categorySub": _category_title(ainfo.get("category_sub")),
        "tags": [_text(t) for t in (ainfo.get("tags") or [])],
        "date": date,
    }


def _page_dict(page):
    items = []
    for aid, ainfo in page.content:
        items.append(_search_item(aid, ainfo))
    total = int(getattr(page, "total", 0) or 0)
    page_number = getattr(page, "page_number", None) or 1
    try:
        page_count = int(page.page_count)
    except Exception:
        page_count = 1 if items else 0
    return {
        "items": items,
        "total": total,
        "page": page_number,
        "pageCount": page_count,
        "hasMore": page_number < page_count,
    }


def _chapters(album):
    chapters = []
    for idx, episode in enumerate(album.episode_list or []):
        photo_id, sort, name = episode[0], episode[1], episode[2]
        title = _text(name).strip() or ("第 %d 话" % (idx + 1))
        chapters.append({
            "id": _text(photo_id),
            "title": title,
            "index": idx,
            "sort": _text(sort),
        })
    return chapters


def _album_dict(album):
    chapters = _chapters(album)
    return {
        "id": _text(album.album_id),
        "title": _text(album.name),
        "author": _text(album.author),
        "authors": [_text(a) for a in (album.authors or [])],
        "description": _text(album.description),
        "tags": [_text(t) for t in (album.tags or [])],
        "works": [_text(w) for w in (album.works or [])],
        "actors": [_text(a) for a in (album.actors or [])],
        "views": _text(album.views),
        "likes": _text(album.likes),
        "pageCount": int(album.page_count or 0),
        "commentCount": int(album.comment_count or 0),
        "pubDate": _text(album.pub_date),
        "updateDate": _text(album.update_date),
        "chapters": chapters,
    }


def _get_album(album_id):
    key = _safe_id(album_id)
    with _LOCK:
        cached = _album_cache.get(key)
    if cached is not None:
        return cached
    album = _client().get_album_detail(key)
    with _LOCK:
        _album_cache[key] = album
    return album


def _get_photo(photo_id):
    key = _safe_id(photo_id)
    with _LOCK:
        cached = _photo_cache.get(key)
    if cached is not None:
        return cached
    photo = _client().get_photo_detail(key, fetch_album=True, fetch_scramble_id=True)
    with _LOCK:
        _photo_cache[key] = photo
    return photo


def _image_size(path):
    try:
        from PIL import Image
        with Image.open(path) as image:
            return int(image.size[0]), int(image.size[1])
    except Exception:
        return 0, 0


# ---------------------------------------------------------------------------
# manga APIs
# ---------------------------------------------------------------------------

def search(query, page=1, order_by="mr", time="a"):
    def body():
        page_number = max(1, int(page or 1))
        result = _client().search(
            _text(query), page_number, 0, _text(order_by or "mr"), _text(time or "a"), "0", None
        )
        return _page_dict(result)
    return _run(body)


def home(page=1, category="0", order_by="mr", time="a"):
    def body():
        page_number = max(1, int(page or 1))
        result = _client().categories_filter(
            page_number, _text(time or "a"), _text(category or "0"), _text(order_by or "mr")
        )
        return _page_dict(result)
    return _run(body)


def album(album_id):
    def body():
        return _album_dict(_get_album(album_id))
    return _run(body)


def photo(photo_id):
    def body():
        photo_obj = _get_photo(photo_id)
        album_obj = photo_obj.from_album
        chapters = _chapters(album_obj) if album_obj is not None else []
        current = -1
        for chapter in chapters:
            if chapter["id"] == _text(photo_obj.photo_id):
                current = chapter["index"]
                break
        return {
            "id": _text(photo_obj.photo_id),
            "title": _text(photo_obj.name),
            "albumId": _text(photo_obj.album_id),
            "albumTitle": _text(album_obj.name) if album_obj is not None else "",
            "index": current,
            "pageCount": len(photo_obj.page_arr or []),
            "tags": [_text(t) for t in (photo_obj.tags or [])],
            "chapters": chapters,
        }
    return _run(body)


def _looks_like_image(path):
    try:
        if not os.path.isfile(path) or os.path.getsize(path) <= 0:
            return False
        with open(path, "rb") as f:
            head = f.read(16)
        if head.startswith(b"\xff\xd8\xff"):
            return True
        if head.startswith(b"\x89PNG\r\n\x1a\n"):
            return True
        if head.startswith(b"GIF87a") or head.startswith(b"GIF89a"):
            return True
        if head[:4] == b"RIFF" and head[8:12] == b"WEBP":
            return True
        return False
    except Exception:
        return False


def covers(album_ids, size="_3x4"):
    def body():
        if isinstance(album_ids, str):
            ids = json.loads(album_ids)
        else:
            ids = list(album_ids)
        cache_dir = _state.get("cache_dir")
        if not cache_dir:
            raise RuntimeError("jm_bridge.init() must be called first")
        cover_dir = os.path.join(cache_dir, "covers")
        os.makedirs(cover_dir, exist_ok=True)
        result = {}
        for raw_id in ids:
            aid = _safe_id(raw_id)
            if not aid:
                continue
            path = os.path.join(cover_dir, "%s%s.jpg" % (aid, _safe_id(size)))
            if _looks_like_image(path):
                result[aid] = path
                continue
            if os.path.isfile(path):
                try:
                    os.remove(path)
                except Exception:
                    pass
            tmp = "%s.%d.%d.tmp.jpg" % (path, os.getpid(), threading.get_ident())
            try:
                _client().download_album_cover(aid, tmp, size)
                if _looks_like_image(tmp):
                    os.replace(tmp, path)
                    result[aid] = path
                else:
                    _log("invalid cover for %s" % aid)
                    try:
                        if os.path.isfile(tmp):
                            os.remove(tmp)
                    except Exception:
                        pass
            except Exception as e:
                _log("cover %s failed: %s" % (aid, e))
                try:
                    if os.path.isfile(tmp):
                        os.remove(tmp)
                except Exception:
                    pass
        return result
    return _run(body)


def fetch_page(photo_id, index, album_id=None, download=False):
    def body():
        cache_dir = _state.get("cache_dir")
        download_dir = _state.get("download_dir")
        if not cache_dir:
            raise RuntimeError("jm_bridge.init() must be called first")

        photo_key = _safe_id(photo_id)
        page_index = int(index)
        aid = _safe_id(album_id) if album_id else None

        # Offline reading must not touch the network: if the page was downloaded and
        # the album id is known, return the local file before resolving the photo.
        if not download and download_dir and aid:
            existing = os.path.join(download_dir, aid, photo_key, "%05d.jpg" % (page_index + 1))
            if os.path.isfile(existing) and os.path.getsize(existing) > 0:
                width, height = _image_size(existing)
                return {"path": existing, "width": width, "height": height, "cached": True}

        photo_obj = _get_photo(photo_key)
        aid = _safe_id(album_id or photo_obj.album_id)

        final_path = None
        if download:
            if not download_dir:
                raise RuntimeError("download directory is not configured")
            target_dir = os.path.join(download_dir, aid, photo_key)
            os.makedirs(target_dir, exist_ok=True)
            final_path = os.path.join(target_dir, "%05d.jpg" % (page_index + 1))
        else:
            target_dir = os.path.join(cache_dir, "pages", photo_key)
            os.makedirs(target_dir, exist_ok=True)
            final_path = os.path.join(target_dir, "%05d.jpg" % (page_index + 1))

        if os.path.isfile(final_path) and os.path.getsize(final_path) > 0:
            width, height = _image_size(final_path)
            return {"path": final_path, "width": width, "height": height, "cached": True}

        image = photo_obj.create_image_detail(page_index)
        tmp_path = final_path + ".part.jpg"
        try:
            _client().download_by_image_detail(image, tmp_path, decode_image=True)
            if not os.path.isfile(tmp_path) or os.path.getsize(tmp_path) == 0:
                raise RuntimeError("下载图片失败：返回内容为空")
            os.replace(tmp_path, final_path)
        finally:
            try:
                if os.path.isfile(tmp_path):
                    os.remove(tmp_path)
            except Exception:
                pass

        width, height = _image_size(final_path)
        return {"path": final_path, "width": width, "height": height, "cached": False}
    return _run(body)
