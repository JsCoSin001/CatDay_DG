(function(global){'use strict';
 const MAX=2147483647;
 function integer(v,min=1){const s=String(v);return /^\d+$/.test(s)&&Number(s)>=min&&Number(s)<=MAX?Number(s):null;}
 function cuts(v){if(typeof v!=='string'||v.length>20000)return null;const s=v.replace(/\s/g,'').replace(/;+$/,'');if(!s)return [];const a=s.split(';');if(a.length>2000)return null;const values=a.map(x=>integer(x.replace(/^\+/,'')));return values.some(x=>x===null)||sum(values)>MAX?null:values;}
 const sum=a=>a.reduce((s,v)=>s+v,0);
 function full(whole,groups,length){const n=integer(whole===''?'0':whole,0);if(n===null)return null;const g=groups.map(cuts);if(g.some(x=>x===null||sum(x)>=length))return null;return {required:n+g.filter(x=>x.length).length,meters:n*length+sum(g.map(sum))};}
 function otherUsage(rows,drafts,current){const pid=rows.find(r=>r.row===current)?.product_id;const result={full:{},partial:{}};for(const r of rows){if(r.row===current||r.product_id!==pid)continue;const d=drafts[r.row];if(!d)continue;for(const x of d.full){const v=full(x.whole,x.groups,x.length);if(v)result.full[x.length]=(result.full[x.length]||0)+v.required;}for(const x of d.partial){const v=cuts(x.cuts);if(v)result.partial[x.id]=(result.partial[x.id]||0)+sum(v);}}return result;}
 function meters(d){return d?sum(d.full.map(x=>full(x.whole,x.groups,x.length)?.meters||0))+sum(d.partial.map(x=>sum(cuts(x.cuts)||[]))):0;}
 function progress(history,row,quantity){const entries=history[row]||[];const planned=sum(entries.map(x=>x.meters));return {planned,remaining:quantity-planned,entries};}
 global.SimplePlanRules={integer,cuts,full,otherUsage,meters,progress,sum};
})(window);
