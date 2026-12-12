"""Run with python tests/test_editor.py and Playwright Chromium."""
import base64
import io
import json
import os
import struct
import tempfile
import zipfile
from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as td, sync_playwright() as engine:
    work = Path(td)
    browser = engine.chromium.launch(executable_path=os.getenv("CHROMIUM") or None, args=["--no-sandbox"])
    p = browser.new_page(accept_downloads=True, viewport={"width": 390, "height": 855})
    p.set_default_timeout(4500)
    err = []
    p.on("pageerror", lambda e: err.append(str(e)))
    p.on("dialog", lambda d: d.accept())
    p.goto((ROOT / "index.html").as_uri())

    def png(name, color):
        path = work / name
        Image.new("RGB", (48, 64), color).save(path)
        return path

    def add(role, paths, mode=None):
        if mode:
            p.select_option("#mode", mode)
        p.select_option("#role", role)
        p.set_input_files("#files", paths)

    def config(button, title, code):
        p.click(button)
        p.fill("#entryName",title)
        p.fill("#entryCode",code)
        p.click("#configForm button[type=submit]")

    def save(button, filename):
        with p.expect_download(timeout=15000) as evt:
            p.click(button)
        evt.value.save_as(work / filename)
        return work / filename

    def unpack(file):
        with zipfile.ZipFile(file) as z:
            assert z.testzip() is None
            return {k:z.read(k) for k in z.namelist()}

    def load(path):
        p.set_input_files("#load", path)
        p.wait_for_function("document.querySelector('#info').textContent.includes('복원') || document.querySelector('#info').textContent.includes('가져왔')")

    assert not p.locator("#mode").is_visible()
    assert p.locator("#role option").count() == 6
    plain=png("01_중립.png","grey")
    red=png("02_미소.png","red")
    blue=png("99_미소.png","blue")
    add("n",[plain,red])
    p.select_option("[id='neutral_*']","1")
    assert "01중립 02미소" in p.input_value("#out")
    assert "앞 0 유지" in p.input_value("#out")
    assert p.locator("#scene option").first.inner_text()=="01 중립"
    add("t",[blue])
    files=unpack(save("#full","plain.zip"))
    assert len(files)==10 and files['t02.webp']!=files['b02.webp']==files['n02.webp']
    assert p.locator("#sample").inner_text()=='![](https://k7m.kr/a/n01.webp)'
    p.click("#cancelR")
    config("#addRole","추가","T")
    assert p.locator("#cfgError").inner_text()
    p.click("#dismiss")
    config("#addRole","겨울","W")
    config("#addMode","원정","a")
    config("#addMode","훈련","x")
    add("w",[blue],"x")
    config("#mList button:first-child","휴가","h")
    config("#rList button:first-child","일상","D")
    assert p.locator("#full").is_enabled(),p.inner_text("#issues")
    main=p.input_value("#out")
    assert "d=일상" in main and "h=휴가" in main and "w=겨울" in main and '군인' not in main
    assert p.evaluate("document.documentElement.scrollWidth")<=390
    files=unpack(save("#full","custom.zip"))
    assert len(files)==24 and files['xw02.webp']!=files['hw02.webp']==files['hd02.webp']
    save("#commit","first.sk5")
    p.fill("#newcode","b")
    p.click("#newwork")
    assert p.locator("#role option").count()==6 and not p.locator("#mode").is_visible()
    p.click('#preset')
    add("n",[red],"*")
    for s in ["g","y"]:
        p.select_option("#neutral_"+s,"1")
    p.select_option("#work","a")
    save('#save','multi.sk5')
    p.reload()
    load(work/'multi.sk5')
    assert p.input_value("#out")==main and p.locator('#work option').count()==2
    p.click('#diff')
    p.get_by_text("추가하거나 덮어쓸 파일이 없습니다.",exact=True).wait_for()
    p.select_option('#fm','x')
    with p.expect_file_chooser() as ch:
        p.locator('.change').first.click()
    ch.value.set_files(png('new.png','green'))
    p.locator('.change').get_by_text('new.png').wait_for()
    diff=unpack(save('#diff','patch.zip'))
    assert list(diff)==['xw02.webp'],list(diff)
    p.click('#cancelR')
    p.get_by_text('기존 Cloudflare Pages용 전체 배포').click()
    pages=unpack(save('#zip','pages.zip'))
    assert '_redirects' in pages and any(x.startswith('b/') for x in pages)
    assert "a/hd01.webp" in pages and "b/gn01.webp" in pages
    for s in pages['_redirects'].decode().splitlines():
        key,target,status=s.split()
        assert key.split('/')[1]==target.split('/')[1] and target[1:] in pages and status=="200"
    for version in [2,3]:
        p.reload()
        f=plain.read_bytes()
        item={"id":"a","settings":["10","10","0.90","1600"],"files":[["image.png",len(f),10,"중립","a","n"]]}
        meta=({"app":"sk2",**item} if version==2 else {"app":"sk3","selected":"a","legacy":"","works":[item]})
        d=json.dumps(meta).encode()
        file=work/("sample.sk"+str(version))
        file.write_bytes(struct.pack("<I",len(d))+d+f)
        load(file)
        old=unpack(save('#full',str(version)+'.zip'))
        assert len(old)==10 and "ym10.webp" in old and "gt10.webp" in old
    add("n",[red],"*")
    assert "10중립 11미소" in p.input_value("#out")
    p.reload()
    add("n",[plain,red])
    p.select_option("[id='neutral_*']","1")
    last=p.locator('#rows input[inputmode=numeric]').last
    def renumber(entry, expected):
        last.fill(entry)
        last.press("Tab")
        assert last.input_value()==expected, (entry,last.input_value())
    renumber("9","09")
    renumber("00","09")
    renumber("200","09")
    add("n",[png("운동.png","green")])
    assert "09미소 10운동" in p.input_value("#out")
    renumber("99","99")
    add("n",[png("카페.png","yellow")])
    assert "99운동 100카페" in p.input_value("#out")
    add("n",[png("저녁.png","purple")])
    renumber("199","199")
    numbers=["01","09","99","100","199"]
    assert p.locator("#rows input[inputmode=numeric]").evaluate_all("els => els.map(e=>e.value)")==numbers
    archive=unpack(save("#full","bounds.zip"))
    assert set(archive)=={f"{r}{n}.webp" for r in "nstbf" for n in numbers}
    save("#commit","bounds.sk5")
    p.reload()
    load(work/"bounds.sk5")
    p.click("#diff")
    p.get_by_text("추가하거나 덮어쓸 파일이 없습니다.",exact=True).wait_for()
    assert p.locator("#rows input[inputmode=numeric]").evaluate_all("els => els.map(e=>e.value)")==numbers
    p.evaluate("""window.SceneNative={choose(name){window.blocks=[];sceneSaveReady(true)},write(b){window.blocks.push(b);return true},finish(){return true}}""")
    assert p.evaluate("nativeDownload('a.zip',new Blob([new Uint8Array(500001)]))")
    assert sum(len(base64.b64decode(s)) for s in p.evaluate('blocks'))==500001
    assert not err,err
    print('PASS: no modes, edit, custom mapping, R2 diff, Pages, .sk2/.sk3/.sk5, native stream mock')
