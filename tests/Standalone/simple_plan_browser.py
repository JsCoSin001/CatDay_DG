"""UI test: renders the actual Blade HTML/JS/CSS with mocked HTTP responses (not Laravel E2E).
Run: python3 tests/Standalone/simple_plan_browser.py -- needs playwright and Chromium.
"""
from pathlib import Path
from playwright.sync_api import sync_playwright
import json,re,os
root=Path(__file__).resolve().parents[2]
html=(root/'resources/views/simple-plan.blade.php').read_text()
html=re.sub(r"\{\{ asset\('([^']+)'\) \}\}\?v=\{\{ filemtime\(public_path\('[^']+'\)\) \}\}",r'/\1',html)
html=html.replace("{{ csrf_token() }}","test-csrf").replace("{{ url('/api/b3/simple-plan') }}","/api/b3/simple-plan").replace("{{ route('b3.page') }}","/")
assert '{{' not in html
workers=[{'user_id':58,'username':'CatDay1','name':'A'},{'user_id':60,'username':'CatDay2','name':'B'}]
order={'order':'TEST/KH1','recipient':'Test & Co','rows':[{'row':8,'product_id':1,'code':'SP1','name':'Dây 1','quantity':1000},{'row':9,'product_id':1,'code':'SP1','name':'Dây 1','quantity':300}]}
existing=[{'id':11,'MaKeHoach':'TEST/KH1_01','NgayKeHoach':'2026-12-04','NguoiNhan':'Test & Co','NguoiTao':'admin','TrangThai':'ACTIVE','username':'CatDay1','items':[]}]
stock={'full':[{'length':500,'actual':5,'reserved':1,'available':4,'snapshot':'f'}], 'partial':[{'id':7,'lot':'LOT-7','start':0,'end':700,'actual':700,'reserved':100,'available':600,'snapshot':'p'}]}
# No HTTP server needed: mock fetch at the browser boundary, exercise actual UI script.
mock = 'const workers='+json.dumps(workers,ensure_ascii=False)+';const order='+json.dumps(order,ensure_ascii=False)+';const existing='+json.dumps(existing,ensure_ascii=False)+';const stock='+json.dumps(stock,ensure_ascii=False)+";window.posted=[];\nwindow.fetch=async (path,opts)=>{\n const action=path.split('/').pop();let result;const body=opts.body instanceof FormData?{}:JSON.parse(opts.body);\n if(action==='import')result={order,token:'test-token',workers};\n else if(action==='status')result={existing,minimum:window.posted.length+2,workers};\n else if(action==='details')result={plans:existing};\n else if(action==='inventory')result={stock,product:order.rows.find(r=>r.row===body.row)};\n else if(action==='save'){window.posted.push(body);result={plan:{id:20+window.posted.length,code:'TEST/KH1_'+String(body.suffix).padStart(2,'0'),worker_id:body.worker_id,row_totals:{8:800},total:800}};}\n else throw new Error(action);\n return new Response(JSON.stringify({success:true,...result}),{status:200,headers:{'Content-Type':'application/json'}});\n};"
html=re.sub(r'<link rel="stylesheet" href="([^"]+)">',lambda m:'<style>'+(root/'public'/m[1].lstrip('/')).read_text()+'</style>',html)
html=re.sub(r'<script defer src="[^"]+"></script>','',html)
html=html.replace('</body>','<script>'+mock+'</script>'+''.join('<script>'+(root/'public/js/cat-day'/f).read_text()+'</script>' for f in ['simple-plan-rules.js','simple-plan.js'])+'</body>')
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1366,'height':900});errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(html)
    page.locator('#sp-file').set_input_files({'name':'test.xlsx','mimeType':'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet','buffer':b'mock'})
    page.get_by_role('button',name='Đọc file Excel').click();page.get_by_role('button',name='Chọn đơn hàng').click()
    page.get_by_role('button',name='Xem chi tiết').click();page.locator('#sp-existing-detail').get_by_text('TEST/KH1_01',exact=True).wait_for()
    page.get_by_role('button',name='Tiếp tục lập kế hoạch',exact=True).click();assert page.locator('#sp-suffix').input_value()=='02'
    page.locator('#sp-worker').select_option('58');page.locator('[data-material="8"] button').click()
    page.locator('[data-field="whole"]').fill('1');page.get_by_role('button',name='+ Cắt lẻ / nhóm').click();page.locator('[data-field="group"]').fill('100')
    page.get_by_role('tab',name='Cuộn lẻ').click();page.locator('[data-field="partial"]').fill('200')
    page.get_by_role('tab',name='Cuộn chẵn').click();assert page.locator('[data-field="whole"]').input_value()=='1';assert page.locator('[data-field="group"]').input_value()=='100'
    assert page.locator('#sp-edit-total').inner_text()=='800';page.get_by_role('button',name='Xác nhận phương án').click()
    page.locator('[data-material="9"] button').click();page.get_by_role('tab',name='Cuộn lẻ').click();page.locator('[data-field="partial"]').fill('401');assert page.locator('#sp-confirm-inventory').is_disabled();page.get_by_role('button',name='Hủy',exact=True).click()
    page.get_by_role('button',name='Lưu kế hoạch').click();page.locator('#sp-saved').wait_for();posted=page.evaluate('window.posted');assert posted[0]['rows'][0]['full'][0]['groups']==['100'];assert posted[0]['rows'][0]['partial'][0]['cuts']=='200';assert posted[0]['worker_id']==58
    page.get_by_role('button',name='Có – Tiếp tục lập kế hoạch').click();page.locator('#sp-saved').wait_for(state='hidden');assert page.locator('#sp-suffix').input_value()=='03';assert page.locator('#sp-worker').input_value()==''
    assert page.locator('[data-material="8"] td').nth(3).inner_text()=='800';assert page.locator('[data-material="8"] td').nth(4).inner_text()=='200';assert page.locator('[data-material="9"] td').nth(3).inner_text()=='0';assert page.locator('#sp-total').inner_text()=='0'
    page.set_viewport_size({'width':390,'height':844});page.locator('[data-material="8"] button').click();page.get_by_role('tab',name='Cuộn lẻ').click();assert page.locator('#sp-panel-partial').is_visible();assert not page.locator('#sp-panel-full').is_visible()
    assert page.locator('#sp-edit-total').inner_text()=='0';assert not errors,errors
    browser.close()
print('PASS browser: import warning/details, tabs preserve draft, shared source validation, save, continuation, mobile layout (mocked API)')
