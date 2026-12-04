import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {SequenceDocument,type State,type Batch} from '../src/collaboration/replica.ts';
const fixtures=JSON.parse(readFileSync(new URL('../../shared-fixtures/crdt-v1.json',import.meta.url),'utf8'));
for(const fixture of fixtures.cases)test(fixture.name,()=>{
  for(const order of [[0,1],[1,0]]){
    let document=new SequenceDocument(fixture.initial as State);
    for(const index of order){const edit=fixture.edits[index];document=document.apply(edit.batch as Batch,edit.actor);}
    assert.equal(document.text(),fixture.text);assert.deepEqual(document.state(),new SequenceDocument(fixture.expected).state());
  }
});
test('Monaco UTF-16 boundaries reject split surrogate pairs',()=>{
  const actor='11111111-1111-4111-8111-111111111111',replica='aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  const empty=new SequenceDocument();const edit=empty.edit(actor,replica,0,0,0,'😀x');const doc=empty.apply(edit.batch,actor);
  assert.equal(doc.text(),'😀x');assert.throws(()=>doc.edit(actor,replica,edit.clock,1,2,''),/SURROGATE/);
  const next=doc.edit(actor,replica,edit.clock,2,3,'đ');assert.equal(doc.apply(next.batch,actor).text(),'😀đ');
});
