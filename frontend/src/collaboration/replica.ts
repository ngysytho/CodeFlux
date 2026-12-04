export interface AtomId { actor: string; replica: string; clock: number }
export interface Atom { id: AtomId; afterId: AtomId | null; value: string; deleted: boolean }
export type Op = { type: 'INSERT'; id: AtomId; afterId: AtomId | null; value: string } | { type: 'DELETE'; targetId: AtomId };
export interface Batch { protocolVersion: 1; ops: Op[] }
export interface State { encoding: 'codemesh-rga'; protocolVersion: 1; atoms: Atom[] }
export const SERVER = '00000000-0000-0000-0000-000000000000';
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
export function checkId(id: AtomId) {
  if (!id || !uuid.test(id.actor) || !uuid.test(id.replica) || !Number.isSafeInteger(id.clock) || id.clock < 1) throw Error('INVALID_UPDATE');
}
const key = (id: AtomId | null) => id ? `${id.actor}/${id.replica}/${id.clock}` : 'ROOT';
const ascii = (a: string, b: string) => a < b ? -1 : a > b ? 1 : 0;
const canonical = (a: AtomId, b: AtomId) => ascii(a.actor,b.actor) || ascii(a.replica,b.replica) || a.clock-b.clock;
const children = (a: Atom, b: Atom) => b.id.clock-a.id.clock || ascii(a.id.actor,b.id.actor) || ascii(a.id.replica,b.id.replica);
const scalar = (s: string) => typeof s === 'string' && [...s].length === 1 && s.codePointAt(0)! !== 0 && !(s.length === 1 && s.charCodeAt(0) >= 0xd800 && s.charCodeAt(0) <= 0xdfff);
export class SequenceDocument {
  private atoms: Map<string,Atom>;
  constructor(state: State = {encoding:'codemesh-rga',protocolVersion:1,atoms:[]}) {
    if (state.encoding !== 'codemesh-rga' || state.protocolVersion !== 1 || !Array.isArray(state.atoms) || state.atoms.length > 30000) throw Error('INVALID_STATE');
    this.atoms = new Map();
    for (const atom of state.atoms) {
      checkId(atom.id); if (atom.afterId) checkId(atom.afterId);
      if (!scalar(atom.value) || typeof atom.deleted !== 'boolean' || this.atoms.has(key(atom.id))) throw Error('INVALID_STATE');
      this.atoms.set(key(atom.id), structuredClone(atom));
    }
    for (const atom of this.atoms.values()) if (atom.afterId && (!this.atoms.has(key(atom.afterId)) || atom.id.clock <= atom.afterId.clock)) throw Error('INVALID_STATE');
    this.validate();
  }
  state(): State { return {encoding:'codemesh-rga',protocolVersion:1,atoms:[...this.atoms.values()].sort((a,b)=>canonical(a.id,b.id)).map(atom=>structuredClone(atom))}; }
  visible(): Atom[] {
    const groups = new Map<string,Atom[]>();
    for (const atom of this.atoms.values()) { const k=key(atom.afterId); const list=groups.get(k) ?? [];list.push(atom);groups.set(k,list); }
    groups.forEach(list=>list.sort(children));
    const stack: Iterator<Atom>[] = [(groups.get('ROOT') ?? [])[Symbol.iterator]()], result: Atom[]=[];let visited=0;
    while(stack.length) {
      const item=stack[stack.length-1]!.next();if(item.done){stack.pop();continue;}
      const atom=item.value;if(++visited>this.atoms.size)throw Error('INVALID_STATE');if(!atom.deleted)result.push(atom);
      const descendants=groups.get(key(atom.id));if(descendants)stack.push(descendants[Symbol.iterator]());
    }
    if(visited!==this.atoms.size)throw Error('INVALID_STATE');return result;
  }
  text() { return this.visible().map(atom=>atom.value).join(''); }
  maxClock() { let max=0;for(const atom of this.atoms.values())max=Math.max(max,atom.id.clock);return max; }
  private validate() {
    if(this.atoms.size>30000 || [...this.atoms.values()].filter(a=>a.deleted).length>25000 || new TextEncoder().encode(this.text()).length>262144)throw Error('LIMIT_EXCEEDED');
  }
  apply(batch: Batch, actor: string, serverGenerated = false): SequenceDocument {
    if(batch.protocolVersion!==1 || !Array.isArray(batch.ops))throw Error('INVALID_UPDATE');
    const result=new SequenceDocument(this.state());
    for(const op of batch.ops) {
      if(op.type==='INSERT') {
        checkId(op.id);if(op.afterId)checkId(op.afterId);
        if(!scalar(op.value) || key(op.id)===key(op.afterId) || (serverGenerated ? op.id.actor!==SERVER : op.id.actor!==actor || op.id.actor===SERVER))throw Error('INVALID_UPDATE');
        const existing=result.atoms.get(key(op.id));
        if(existing){if(key(existing.afterId)!==key(op.afterId)||existing.value!==op.value)throw Error('INVALID_UPDATE');continue;}
        if(op.afterId&&!result.atoms.has(key(op.afterId)))throw Error('MISSING_DEPENDENCY');
        if(op.afterId&&op.id.clock<=op.afterId.clock)throw Error('INVALID_UPDATE');
        result.atoms.set(key(op.id),{id:structuredClone(op.id),afterId:structuredClone(op.afterId),value:op.value,deleted:false});
      }else if(op.type==='DELETE') {
        checkId(op.targetId);const atom=result.atoms.get(key(op.targetId));if(!atom)throw Error('MISSING_DEPENDENCY');result.atoms.set(key(op.targetId),{...atom,deleted:true});
      }else throw Error('INVALID_UPDATE');
      if(result.atoms.size>30000)throw Error('LIMIT_EXCEEDED');
    }
    result.validate();return result;
  }
  edit(actor: string, replica: string, clock: number, start: number, end: number, text: string): {batch: Batch;clock: number} {
    const visible=this.visible();let offset=0,from=-1,to=-1;
    for(let i=0;i<=visible.length;i++){
      if(offset===start)from=i;if(offset===end)to=i;if(i<visible.length)offset+=visible[i]!.value.length;
    }
    if(from<0||to<from||end>offset)throw Error('OFFSET_SPLITS_SURROGATE');
    const ops: Op[]=visible.slice(from,to).map(atom=>({type:'DELETE',targetId:atom.id}));
    let afterId=from?visible[from-1]!.id:null;clock=Math.max(clock,this.maxClock());
    for(const value of text){const id={actor,replica,clock:++clock};checkId(id);if(!scalar(value))throw Error('INVALID_UPDATE');ops.push({type:'INSERT',id,afterId,value});afterId=id;}
    return {batch:{protocolVersion:1,ops},clock};
  }
}
export function canonicalOps(ops: Op[]): string {
  return JSON.stringify(ops.map(op=>op.type==='INSERT'?{type:'INSERT',id:op.id,afterId:op.afterId,value:op.value}:{type:'DELETE',targetId:op.targetId}));
}
