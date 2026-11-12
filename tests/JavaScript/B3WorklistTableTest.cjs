'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const root = path.resolve(__dirname, '../..');

test('worklist displays eleven columns, continuous row numbers and the cut marker pairs', () => {
  const lotElements = Array.from({length:4}, () => ({}));
  const nodes = {'plan-table-body': {querySelectorAll:()=>lotElements}, 'result-summary': {}};
  const document = {addEventListener() {}, querySelector: selector => nodes[selector.slice(1)] || null};
  const state = {page: 2, worklist: [400, 70, 100, 150].map((length, index) => ({
    ma_ke_hoach: 'KH001', ten_san_pham: 'Dây điện A & B', standard_length: 400,
    tinh_trang: index === 0 ? 'Chưa thực hiện (0/20)' : 'Chưa thực hiện',
    chieu_dai_lay: length, so_luong_cuon: index === 0 ? 20 : null,
    so_cuon_cat_le: index === 0 ? null : 1,
    so_truoc_cat: index === 1 ? [0, 500] : null, lot: 'LOT-' + index,
  }))};
  const context = {window: {B3State: state, B3Api: {}}, document, setTimeout, clearTimeout};
  const source = fs.readFileSync(path.join(root, 'public/js/cat-day/cat-day-ui.js'), 'utf8');
  vm.runInNewContext(source.replace(/\}\)\(\);\s*$/, 'globalThis.renderTable = renderTable;})();'), context);
  context.renderTable();
  const rows = [...nodes['plan-table-body'].innerHTML.matchAll(/<tr>(.*?)<\/tr>/gs)]
    .map(match => [...match[1].matchAll(/<td[^>]*>(.*?)<\/td>/g)].map(cell => cell[1]));
  assert.equal(rows.length, 4);
  rows.forEach((row, index) => {
    assert.equal(row.length, 11);
    assert.equal(row[0], String(11 + index));
    assert.equal(row[2], 'Dây điện A &amp; B');
    assert.equal(row[3], '<span class="b3-lot-value"></span>');
    assert.deepEqual(lotElements[index],{textContent:'LOT-'+index,title:'LOT-'+index});
    assert.equal(row[5], index === 0 ? '20' : '');
    assert.equal(row[6], index === 0 ? '' : '1');
    assert.equal(row[7], String([400, 70, 100, 150][index]));
    assert.deepEqual(row.slice(8), [index === 1 ? '0 - 500' : '', '', '']);
  });
  const blade = fs.readFileSync(path.join(root, 'resources/views/b3/worklist-table.blade.php'), 'utf8');
  const headers = [...blade.matchAll(/<th(?:\s[^>]*)?>(.*?)<\/th>/g)].map(match => match[1]);
  assert.deepEqual(headers, ['STT', 'Mã kế hoạch', 'Tên sản phẩm', 'Lot', 'Tình trạng',
    'SL cuộn chẵn', 'SL cắt lẻ', 'Chiều dài lấy', 'Số trước cắt', 'Số đã cắt', 'Số còn lại']);
});

test('LOT is bounded to one line with ellipsis and keeps the full value as text', () => {
  const lotElement = {};
  const nodes = {'plan-table-body': {querySelectorAll:()=>[lotElement]}, 'result-summary': {}};
  const document = {addEventListener() {}, querySelector: selector => nodes[selector.slice(1)] || null};
  const lot = 'cuontp;264772;400;\r\n' + 'X'.repeat(200) + '\"<&';
  const state = {page: 1, worklist: [{lot}]};
  const context = {window: {B3State: state, B3Api: {}}, document, setTimeout, clearTimeout};
  const source = fs.readFileSync(path.join(root, 'public/js/cat-day/cat-day-ui.js'), 'utf8');
  vm.runInNewContext(source.replace(/\}\)\(\);\s*$/, 'globalThis.renderTable = renderTable;})();'), context);
  context.renderTable();
  assert.deepEqual(lotElement,{textContent:lot,title:lot});
  assert.ok(!nodes['plan-table-body'].innerHTML.includes(lot));
  const css = fs.readFileSync(path.join(root, 'public/css/cat-day/cat-day-ui.css'), 'utf8');
  const rule = css.match(/\.b3-lot-value\s*\{([^}]+)\}/)?.[1] || '';
  assert.match(css, /\.app-table thead th:nth-child\(4\)\s*\{\s*width: 200px;/);
  for (const property of ['max-width: 100%', 'overflow: hidden',
    'white-space: nowrap', 'text-overflow: ellipsis']) assert.ok(rule.includes(property), property);
});
