'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const root = path.resolve(__dirname, '../..');

function harness() {
  const nodes = {'plan-table-body': {}, 'completed-plan-table-body': {}, 'result-summary': {},
    'pending-worklist': {open:true},
    'completed-worklist': {open:false, addEventListener(_, handler) {this.toggle = handler;}}};
  const document = {addEventListener() {}, querySelector: selector => nodes[selector.slice(1)] || null};
  const sandbox = {window: {}, document, setTimeout, clearTimeout};
  const calls = [];
  let totals = {pending:12, completed:13};
  function result(section, requestedPage) {
    const total = totals[section], last_page = Math.max(1, Math.ceil(total/10));
    const page = Math.min(requestedPage,last_page);
    const rows = Array.from({length:Math.min(10,total-(page-1)*10)}, (_,index) => ({
      ma_ke_hoach: section + '-' + (index + 1 + (page-1)*10), completed:section === 'completed',
      tinh_trang:section === 'completed' ? 'Đã thực hiện' : 'Đang thực hiện',
    }));
    return {rows,page,last_page,total};
  }
  let respond = async (section,page) => result(section,page);
  sandbox.window.B3Api = {
    allWorklist: async (section,page) => {calls.push([section,page]);return respond(section,page);},
    worklist: async (planId,section,page) => {calls.push([section,page,planId]);return result(section,page);},
  };
  vm.runInNewContext(fs.readFileSync(path.join(root, 'public/js/cat-day/b3-state.js'), 'utf8'), sandbox);
  const source = fs.readFileSync(path.join(root, 'public/js/cat-day/cat-day-ui.js'), 'utf8');
  vm.runInNewContext(source.replace(/\}\)\(\);\s*$/, 'globalThis.worklistTest={changePlanScope,loadWorklist,go,bindPagination};})();'), sandbox);
  sandbox.worklistTest.bindPagination();
  const panel = nodes['completed-worklist'];
  return {state:sandbox.window.B3State, api:sandbox.worklistTest, nodes, calls, result,
    setTotals: value=>{totals=value;}, respondWith: value=>{respond=value;},
    open:()=>{panel.open=true;return panel.toggle({currentTarget:panel});}, close:()=>{panel.open=false;},
  };
}

test('history is lazy and page navigation requests only the selected table page', async () => {
  const h = harness();
  await h.api.changePlanScope(null,true);
  assert.deepEqual(h.calls,[['pending',1]]);
  assert.equal(h.nodes['completed-worklist'].open,false);
  assert.equal((h.nodes['plan-table-body'].innerHTML.match(/<tr>/g)||[]).length,10);

  await h.api.go(2);
  assert.match(h.nodes['plan-table-body'].innerHTML,/text-end">11<\/td><td>pending-11/);
  await h.open();
  await h.api.go(2,true);
  assert.deepEqual(h.calls,[['pending',1],['pending',2],['completed',1],['completed',2]]);
  assert.match(h.nodes['completed-plan-table-body'].innerHTML,/text-end">11<\/td><td>completed-11/);
  assert.equal(h.state.page,2);
});

test('save refreshes the visible pages and delays history refresh while collapsed', async () => {
  const h = harness();
  await h.api.changePlanScope(null,true);
  await h.api.go(2);
  await h.open();
  h.setTotals({pending:9, completed:16});
  await h.api.loadWorklist();
  assert.deepEqual(h.calls.slice(-2),[['completed',1],['pending',2]]);
  assert.equal(h.state.page,1);

  h.close();
  await h.api.loadWorklist();
  assert.deepEqual(h.calls.slice(-1),[['pending',1]]);
  await h.open();
  assert.deepEqual(h.calls.slice(-1),[['completed',1]]);
});

test('a history response from the previous scope is discarded', async () => {
  const h = harness();
  await h.api.changePlanScope(null,true);
  let resolveHistory;
  h.respondWith(()=>new Promise(resolve=>{resolveHistory=resolve;}));
  const request = h.open();
  await h.api.changePlanScope({id:5,ma_ke_hoach:'KH5'},false);
  resolveHistory(h.result('completed',1));
  await request;
  assert.equal(h.nodes['completed-worklist'].open,false);
  assert.equal(h.nodes['completed-plan-table-body'].innerHTML,'');
  await h.open();
  assert.deepEqual(h.calls.slice(-1),[['completed',1,5]]);
});

test('reopening retries a failed history refresh after save', async () => {
  const h = harness();
  await h.api.changePlanScope(null,true);
  await h.open();
  h.respondWith(async (section,page)=>{
    if(section==='completed')throw Error('Offline');
    return h.result(section,page);
  });
  await h.api.loadWorklist();
  assert.deepEqual(h.calls.slice(-2),[['completed',1],['pending',1]]);
  h.close();
  h.respondWith(async (section,page)=>h.result(section,page));
  await h.open();
  assert.deepEqual(h.calls.slice(-1),[['completed',1]]);
});
