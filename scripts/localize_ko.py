#!/usr/bin/env python3
"""저장소 전체의 UI 문자열(중국어)을 한국어로 치환한다.

- 소스 코드는 로컬로 내려받지 않고 GitHub Actions 러너에서만 처리한다.
- 번역은 Anthropic API(ANTHROPIC_API_KEY 시크릿)로 수행한다.
- 같은 원문은 항상 같은 번역으로 치환되므로, 문자열을 키로 비교하는 코드도 일관되게 유지된다.

환경변수
  L10N_ENGINE        nllb(기본, 오프라인 모델·키 불필요) | anthropic
  ANTHROPIC_API_KEY  (L10N_ENGINE=anthropic 일 때만 필요)
  L10N_MODEL         기본 claude-sonnet-5-5
  L10N_ROOT          기본 .
  L10N_DRY           1이면 API 호출 없이 "[KO]" 접두사만 붙여 구조 테스트
"""
import json
import os
import re
import shutil
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(os.environ.get("L10N_ROOT", ".")).resolve()
MODEL = os.environ.get("L10N_MODEL", "claude-sonnet-5-5")
KEY = os.environ.get("ANTHROPIC_API_KEY", "")
DRY = os.environ.get("L10N_DRY") == "1"
ENGINE = os.environ.get("L10N_ENGINE", "nllb")      # nllb(오프라인, 키 불필요) | anthropic
NLLB_MODEL = os.environ.get("L10N_NLLB_MODEL", "facebook/nllb-200-distilled-600M")
CACHE_PATH = ROOT / ".l10n-cache.json"

HAN = re.compile(r"[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]")
HANGUL = re.compile(r"[\uac00-\ud7a3]")
SKIP_DIRS = {".git", "node_modules", "build", ".gradle", ".idea", "vendor",
             "dist", ".github", "scripts", "__pycache__", ".dart_tool",
             "third_party", "docs", "release", ".buildlogs", "tools", ".workbuddy-ai",
             ".kotlin"}
MAX_FILE = 2 * 1024 * 1024

DQ = r'"((?:[^"\\\n]|\\.)*)"'
SQ = r"'((?:[^'\\\n]|\\.)*)'"
BT = r"`([^`]*)`"

CODE_RE = {
    ".go": re.compile(DQ + "|" + BT),
    ".java": re.compile(DQ),
    ".kt": re.compile(DQ),
    ".kts": re.compile(DQ),
    ".json": re.compile(DQ),
    ".js": re.compile("|".join([DQ, SQ, BT])),
    ".jsx": re.compile("|".join([DQ, SQ, BT])),
    ".ts": re.compile("|".join([DQ, SQ, BT])),
    ".tsx": re.compile("|".join([DQ, SQ, BT])),
    ".vue": re.compile("|".join([DQ, SQ, BT])),
    ".dart": re.compile("|".join([DQ, SQ])),
}
XML_EXT = {".xml", ".html", ".htm"}
XML_RE = re.compile(
    r"(?P<open><(?P<t>string|item)\b[^>]*(?<!/)>)(?P<body>.*?)(?P<close></(?P=t)>)"
    r'|="(?P<attr>[^"<>]*)"'
    r"|>(?P<text>[^<>]+)(?=<)",
    re.S,
)

SYSTEM = """You are a professional software localizer translating Chinese UI strings of an Android/desktop app into natural Korean.
Input: a JSON array of strings. Output: ONLY a JSON array of the same length, same order, each item the Korean translation. No markdown fences, no commentary.
Rules:
- Use polite, concise UI Korean (해요체 or 합쇼체 consistently; short labels as nouns).
- Keep unchanged: placeholders (%s %d %1$s {0} {name} ${x}), escape sequences (\\n \\t \\" \\'), HTML/XML tags and entities, URLs, file paths, code identifiers, English words, numbers, product/brand names (e.g. Xiaohe, Aether).
- Keep the full-width colon ： exactly as written (the app parses log lines with it); never convert it to ':'.
- Tokens like [[M0]] are fixed glossary markers: copy them verbatim, keep each exactly once where its meaning belongs, and write the sentence so it reads naturally around them.
- Translate only the Chinese parts; leave the rest as is.
- Do not add or remove punctuation that affects syntax. Never output a raw newline inside an item (keep \\n as written).
- Translate technical terms in the usual Korean way (代理->프록시, 节点->노드, 订阅->구독, 规则->규칙, 全局->전역, 直连->직접 연결)."""

TOKEN_RE = re.compile(
    r"%(?:\d+\$)?[-+#0 ]*\d*(?:\.\d+)?[a-zA-Z@]|\{[^{}]*\}|\$\{[^}]*\}|\$\{|\$[A-Za-z_][A-Za-z0-9_]*|\[\[[ME]\d+\]\]"
    r"|\\[ntr\"']|<[^<>]+>|&[a-zA-Z]+;|&#\d+;"
)


MARKER_RE = re.compile(
    r'(?:contains|startsWith|endsWith|indexOf|HasPrefix|HasSuffix|Contains|ContainsAny|Index)'
    r'\([^"()\n]*?"((?:[^"\\\n]|\\.)*)"')
MARKERS = []          # 코드가 부분 문자열로 비교하는 한자 조각 (번역 후에도 일치해야 함)
GLOSS = {}            # 마커 -> 한국어


def prepare(src):
    """마커를 [[Mn]] 로 바꿔 모델이 건드리지 못하게 한다."""
    if not GLOSS or src in GLOSS:
        return src
    for i, m in sorted(enumerate(MARKERS), key=lambda x: -len(x[1])):
        if m in src:
            src = src.replace(m, f"[[M{i}]]")
    return src


def restore(dst):
    if not GLOSS:
        return dst
    return re.sub(r"\[\[M(\d+)\]\]", lambda m: GLOSS[MARKERS[int(m.group(1))]], dst)


def tokens(s):
    return sorted(TOKEN_RE.findall(s))


# ---------------------------------------------------------------- 번역 -----
_cache = {}
if CACHE_PATH.exists():
    try:
        _cache = json.loads(CACHE_PATH.read_text(encoding="utf-8"))
    except Exception:
        _cache = {}


def save_cache():
    CACHE_PATH.write_text(json.dumps(_cache, ensure_ascii=False, indent=0), encoding="utf-8")


_nllb = None
SPLIT_RE = None


def _split_re():
    global SPLIT_RE
    if SPLIT_RE is None:
        SPLIT_RE = re.compile("(" + TOKEN_RE.pattern + r"|：)")
    return SPLIT_RE


def nllb_translate(strings):
    """형식 토큰은 건드리지 않고, 그 사이의 한자 조각만 번역한다."""
    global _nllb
    pieces = {}
    plans = []
    for s in strings:
        parts = _split_re().split(s)
        plans.append(parts)
        for i, part in enumerate(parts):
            if i % 2 == 0 and HAN.search(part):
                pieces[part.strip()] = None
    todo = [p for p in pieces if p]
    if todo:
        if _nllb is None:
            import torch
            from transformers import AutoModelForSeq2SeqLM, AutoTokenizer
            print(f"NLLB 모델 로딩: {NLLB_MODEL}")
            tok = AutoTokenizer.from_pretrained(NLLB_MODEL, src_lang="zho_Hans")
            mdl = AutoModelForSeq2SeqLM.from_pretrained(NLLB_MODEL).eval()
            _nllb = (torch, tok, mdl)
        torch, tok, mdl = _nllb
        bos = tok.convert_tokens_to_ids("kor_Hang")
        todo.sort(key=len)
        for i in range(0, len(todo), 16):
            chunk = todo[i:i + 16]
            enc = tok(chunk, return_tensors="pt", padding=True, truncation=True, max_length=256)
            with torch.no_grad():
                out = mdl.generate(**enc, forced_bos_token_id=bos, num_beams=4,
                                   max_new_tokens=256)
            for src, dst in zip(chunk, tok.batch_decode(out, skip_special_tokens=True)):
                pieces[src] = apply_glossary(src, clean_piece(dst.strip()))
    res = []
    for parts in plans:
        buf = []
        for i, part in enumerate(parts):
            if i % 2 == 0 and HAN.search(part):
                lead = part[: len(part) - len(part.lstrip())]
                trail = part[len(part.rstrip()):]
                buf.append(lead + (pieces.get(part.strip()) or part.strip()) + trail)
            else:
                buf.append(part)
        res.append("".join(buf))
    return res


def clean_piece(dst):
    """모델이 조각 안에 몰래 넣은 형식 문자(%s, {..}, <..>, [[..]], \\, 전각 콜론)를 제거해 검증 실패를 막는다."""
    dst = TOKEN_RE.sub("", dst)
    dst = dst.replace("\\", "").replace("：", ":").replace("[[", "[").replace("]]", "]")
    return dst.strip() or dst


GLOSSARY = {}
_g = Path(__file__).with_name("glossary_ko.json")
if _g.exists():
    GLOSSARY = json.loads(_g.read_text(encoding="utf-8"))


def apply_glossary(src, dst):
    """glossary_ko.json 의 {"원문 조각 전체": "한국어"} 는 번역 결과를 덮어쓴다."""
    return GLOSSARY.get(src, dst)


def api(strings, extra=""):
    if DRY:
        return ["[KO]" + s for s in strings]
    if ENGINE == "nllb":
        return nllb_translate(strings)
    body = {
        "model": MODEL,
        "max_tokens": 8000,
        "system": SYSTEM + extra,
        "messages": [{"role": "user", "content": json.dumps(strings, ensure_ascii=False)}],
    }
    last = None
    for attempt in range(5):
        req = urllib.request.Request(
            "https://api.anthropic.com/v1/messages",
            data=json.dumps(body).encode("utf-8"),
            headers={"x-api-key": KEY, "anthropic-version": "2023-06-01",
                     "content-type": "application/json"},
        )
        try:
            with urllib.request.urlopen(req, timeout=180) as r:
                data = json.loads(r.read().decode("utf-8"))
            text = "".join(b.get("text", "") for b in data["content"] if b.get("type") == "text").strip()
            text = re.sub(r"^```(?:json)?\s*|\s*```$", "", text)
            out = json.loads(text)
            if isinstance(out, list) and len(out) == len(strings) and all(isinstance(x, str) for x in out):
                return out
            last = "응답 형식 불일치"
        except urllib.error.HTTPError as e:
            last = f"HTTP {e.code}: {e.read().decode('utf-8', 'ignore')[:200]}"
            if e.code in (400, 401, 403, 404):
                raise SystemExit(f"::error::API 오류 {last}")
        except Exception as e:  # 네트워크/파싱
            last = repr(e)
        time.sleep(2 * (attempt + 1))
    return None


def translate_batch(strings):
    out = api(strings)
    if out is not None:
        return out
    if len(strings) == 1:
        return [None]
    mid = len(strings) // 2
    return translate_batch(strings[:mid]) + translate_batch(strings[mid:])


def valid(src, dst):
    return (isinstance(dst, str) and dst.strip() and tokens(src) == tokens(dst)
            and src.count("：") == dst.count("："))


def translate_all(units):
    if MARKERS and not GLOSS:
        translate_plain(set(MARKERS))
        for m in MARKERS:
            if m in _cache:
                GLOSS[m] = wrap_ws(m, _cache[m])
            else:
                GLOSS[m] = m
        print(f"마커 {len(MARKERS)}개 고정")
    translate_plain({u for u in units if u not in GLOSS})


def translate_plain(units):
    todo = [u for u in sorted(units) if u not in _cache]
    print(f"번역 대상: 고유 문자열 {len(units)}개 (캐시 제외 {len(todo)}개)")
    batch, size, done = [], 0, 0

    def flush():
        nonlocal batch, size, done
        if not batch:
            return
        prep = [prepare(x) for x in batch]
        res = translate_batch(prep)
        bad = []
        for s, ps, d in zip(batch, prep, res):
            if valid(ps, d):
                _cache[s] = restore(d.strip("\n"))
            else:
                bad.append((s, ps))
        # 실패 항목은 한 개씩 재시도
        for s, ps in bad:
            r = api([ps], "\nBe extremely careful to preserve every placeholder, [[Mn]] marker and tag exactly.")
            if r and valid(ps, r[0]):
                _cache[s] = restore(r[0])
            else:
                print(f"::warning::번역 실패(원문 유지): {s[:60]}")
        done += len(batch)
        print(f"  진행 {done}/{len(todo)}")
        save_cache()
        batch, size = [], 0

    for s in todo:
        batch.append(s)
        size += len(s)
        if len(batch) >= 50 or size > 6000:
            flush()
    flush()


# -------------------------------------------------------------- 치환 규칙 --
def fix_amp(s):
    return re.sub(r"&(?!(?:[a-zA-Z]+|#\d+|#x[0-9a-fA-F]+);)", "&amp;", s)


def fix(kind, out):
    out = out.replace("\r", "").replace("\n", "\\n") if kind in ("dq", "sq", "android") else out
    if kind == "dq":
        out = re.sub(r'(?<!\\)"', r'\\"', out)
    elif kind == "sq":
        out = re.sub(r"(?<!\\)'", r"\\'", out)
    elif kind == "bt":
        out = out.replace("`", "'")
    elif kind == "android":
        out = re.sub(r"(?<!\\)'", r"\\'", out)
        out = fix_amp(out)
    elif kind == "attr":
        out = fix_amp(out).replace('"', "&quot;")
    else:
        out = fix_amp(out)
    return out


def wrap_ws(src, dst):
    lead = src[: len(src) - len(src.lstrip())]
    trail = src[len(src.rstrip()):]
    return lead + dst.strip() + trail



# ----------------------------------------------------- Kotlin 문자열 파서 --
# 정규식으로는 "...${o.optInt("count")}..." 처럼 ${} 안에 따옴표가 중첩된 문자열을
# 처리할 수 없다. 문자열을 직접 읽고, ${...}/$name 은 [[E0]] 자리표시자로 바꿔 번역한 뒤 복원한다.
KT_IDENT = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
KT_CHAR = re.compile(r"'(?:\\u[0-9a-fA-F]{4}|\\.|[^'\\\n])'")


def kt_expr(text, k, fn):
    n = len(text)
    depth = 1
    buf = []
    while k < n:
        ch = text[k]
        if ch == '"':
            if text.startswith('"""', k):
                j = text.find('"""', k + 3)
                j = n if j < 0 else j + 3
                buf.append(text[k:j])
                k = j
                continue
            sub, k = kt_string(text, k, fn)
            buf.append(sub)
            continue
        if ch == "'":
            m = KT_CHAR.match(text, k)
            if m:
                buf.append(m.group(0))
                k = m.end()
                continue
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return "".join(buf), k + 1
        buf.append(ch)
        k += 1
    return "".join(buf), k


def kt_string(text, i, fn):
    n = len(text)
    j = i + 1
    lit, exprs = [], []
    closed = False
    while j < n:
        ch = text[j]
        if ch == "\\":
            lit.append(text[j:j + 2])
            j += 2
        elif ch == '"':
            j += 1
            closed = True
            break
        elif ch == "\n":
            break
        elif ch == "$" and text.startswith("{", j + 1):
            expr, j = kt_expr(text, j + 2, fn)
            exprs.append(("${" + expr + "}",) * 2)
            lit.append(f"[[E{len(exprs) - 1}]]")
        elif ch == "$" and KT_IDENT.match(text, j + 1):
            m = KT_IDENT.match(text, j + 1)
            exprs.append(("$" + m.group(0), "${" + m.group(0) + "}"))   # (원문 표기, 번역 후 안전 표기)
            lit.append(f"[[E{len(exprs) - 1}]]")
            j = m.end()
        else:
            lit.append(ch)
            j += 1
    if not closed:
        return text[i:i + 1], i + 1          # 비정상 입력: 손대지 않음
    inner = "".join(lit)
    new = fn(inner, "dq") if HAN.search(inner) else None
    res = inner if new is None else new
    for k, (orig, safe) in enumerate(exprs):
        # 번역된 문자열에서는 $name 뒤에 한글이 붙어도 식별자로 읽히지 않도록 ${name} 으로 쓴다
        res = res.replace(f"[[E{k}]]", orig if new is None else safe)
    return '"' + res + '"', j


def kt_transform(text, fn):
    out = []
    i, n = 0, len(text)
    while i < n:
        if text.startswith("//", i):
            j = text.find("\n", i)
            j = n if j < 0 else j
            out.append(text[i:j])
            i = j
        elif text.startswith("/*", i):
            j = text.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append(text[i:j])
            i = j
        elif text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append(text[i:j])
            i = j
        elif text[i] == '"':
            sub, i = kt_string(text, i, fn)
            out.append(sub)
        elif text[i] == "'":
            m = KT_CHAR.match(text, i)
            if m:
                out.append(m.group(0))
                i = m.end()
            else:
                out.append("'")
                i += 1
        else:
            out.append(text[i])
            i += 1
    return "".join(out)


def transform(text, ext, fn):
    """text 안의 한자 포함 문자열 리터럴에 fn(inner, kind)->새 inner|None 적용."""
    if ext in (".kt", ".kts"):
        return kt_transform(text, fn)
    if ext in XML_EXT:
        def cb(m):
            if m.group("t"):
                body = m.group("body")
                if HAN.search(body):
                    new = fn(body, "android")
                    if new is not None:
                        return m.group("open") + new + m.group("close")
                return m.group(0)
            if m.group("attr") is not None:
                a = m.group("attr")
                if HAN.search(a):
                    new = fn(a, "attr")
                    if new is not None:
                        return '="' + new + '"'
                return m.group(0)
            t = m.group("text")
            if t is not None and HAN.search(t):
                new = fn(t, "text")
                if new is not None:
                    return ">" + new
            return m.group(0)
        return XML_RE.sub(cb, text)

    rx = CODE_RE.get(ext)
    if rx is None:
        return text
    kinds = {".go": ["dq", "bt"], ".java": ["dq"], ".kt": ["dq"], ".kts": ["dq"], ".json": ["dq"],
             ".dart": ["dq", "sq"]}.get(ext, ["dq", "sq", "bt"])
    quote = {"dq": '"', "sq": "'", "bt": "`"}

    def cb(m):
        for i, kind in enumerate(kinds, 1):
            inner = m.group(i)
            if inner is not None:
                if HAN.search(inner):
                    new = fn(inner, kind)
                    if new is not None:
                        q = quote[kind]
                        return q + new + q
                return m.group(0)
        return m.group(0)
    return rx.sub(cb, text)


def iter_files():
    for dp, dns, fns in os.walk(ROOT):
        dns[:] = [d for d in dns if d not in SKIP_DIRS]
        for f in fns:
            if f.startswith(".l10n") or f.endswith("_test.go"):
                continue
            p = Path(dp) / f
            ext = p.suffix.lower()
            if ext in CODE_RE or ext in XML_EXT:
                try:
                    if p.stat().st_size <= MAX_FILE:
                        yield p, ext
                except OSError:
                    pass


def read(p):
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return None


# ------------------------------------------------------------------ 메인 ---
def main():
    if not DRY and ENGINE == "anthropic" and not KEY:
        raise SystemExit("::error::ANTHROPIC_API_KEY 시크릿이 설정되지 않았습니다.")

    files = []
    units = set()
    found = set()
    for p, ext in iter_files():
        t = read(p)
        if t is None or not HAN.search(t):
            continue
        for m in MARKER_RE.finditer(t):
            if HAN.search(m.group(1)):
                found.add(m.group(1))
        files.append((p, ext, t))
        transform(t, ext, lambda inner, kind: units.add(inner) or None)
    MARKERS.extend(sorted(found))
    print(f"한자 포함 파일 {len(files)}개 / 고유 문자열 {len(units)}개")

    if units:
        translate_all(units)

    changed = 0
    for p, ext, t in files:
        def fn(inner, kind):
            tr = _cache.get(inner)
            if not tr:
                return None
            out = fix(kind, tr)
            if ext in (".kt", ".kts"):
                out = re.sub(r"(?<!\\)\$", r"\\$", out)     # 번역문의 리터럴 $ 는 템플릿이 되지 않게
            return wrap_ws(inner, out)
        new = transform(t, ext, fn)
        if new != t:
            p.write_text(new, encoding="utf-8")
            changed += 1
    print(f"수정된 파일: {changed}개")

    post_patch()

    # 안드로이드: values-zh* -> values-ko 복사 (한국어 기기에서도 한국어 리소스가 선택되도록)
    for res in {p.parent.parent for p in ROOT.rglob("strings.xml")
                if p.parent.name.startswith("values") and not (set(p.parts) & SKIP_DIRS)}:
        ko = res / "values-ko"
        cands = sorted([d for d in res.glob("values-zh*") if d.is_dir()],
                       key=lambda d: (d.name != "values-zh-rCN", d.name != "values-zh", d.name))
        for d in cands:
            for f in d.glob("*.xml"):
                dst = ko / f.name
                if not dst.exists():
                    ko.mkdir(exist_ok=True)
                    shutil.copy(f, dst)

    # 잔여 확인
    remain = []
    for p, ext in iter_files():
        t = read(p)
        if t and HAN.search(t):
            transform(t, ext, lambda inner, kind, p=p: remain.append((str(p.relative_to(ROOT)), inner)) or None)
    rep = ["# 한글화 결과", "", f"- 수정된 파일: {changed}개", f"- 번역되지 않은 한자 문자열: {len(remain)}개", ""]
    for f, s in remain[:200]:
        rep.append(f"- `{f}`: {s[:80]}")
    (ROOT / "l10n-report.md").write_text("\n".join(rep), encoding="utf-8")
    if remain:
        print(f"::warning::번역되지 않은 한자 문자열 {len(remain)}개 (l10n-report.md 참고)")
    save_cache()


def post_patch():
    """번역기가 의미를 바꿀 수 있는 앱 고유 항목을 고정한다."""
    for p in ROOT.rglob("AppLang.kt"):
        if set(p.parts) & SKIP_DIRS:
            continue
        t = read(p)
        if t:
            n = re.sub(r'("zh"\s+to\s+)"[^"]*"', r'\1"한국어"', t)
            if n != t:
                p.write_text(n, encoding="utf-8")
                print(f"언어 옵션 라벨 고정: {p.relative_to(ROOT)}")


def gen_android_ko(base, ko):
    text = read(base)
    if not text:
        return
    rx = re.compile(r"<string\b(?P<attrs>[^>]*)(?<!/)>(?P<body>.*?)</string>", re.S)
    items = []
    for m in rx.finditer(text):
        attrs, body = m.group("attrs"), m.group("body")
        if 'translatable="false"' in attrs or "<![CDATA[" in body:
            continue
        if not re.search(r"[A-Za-z]{2,}", body) or body.strip().startswith("@"):
            continue
        items.append((attrs, body))
    if not items:
        return
    units = {b for _, b in items}
    translate_all(units)
    out = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    for attrs, body in items:
        tr = _cache.get(body)
        if tr:
            out.append(f"    <string{attrs}>{wrap_ws(body, fix('android', tr))}</string>")
    out.append("</resources>")
    ko.mkdir(exist_ok=True)
    (ko / "strings.xml").write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"values-ko 생성: {ko / 'strings.xml'} ({len(out) - 3}개)")


if __name__ == "__main__":
    main()
