import type{Batch,State}from './replica';
export interface Pending{operationId:string;actor:string;workspaceId:string;fileId:string;replica:string;clock:number;created:number;batch:Batch;ack?:string}
interface Baseline{actor:string;workspaceId:string;fileId:string;revision:string;state:State}
function result<T>(request:IDBRequest<T>):Promise<T>{return new Promise((resolve,reject)=>{request.onsuccess=()=>resolve(request.result);request.onerror=()=>reject(request.error);});}
function complete(tx:IDBTransaction):Promise<void>{return new Promise((resolve,reject)=>{tx.oncomplete=()=>resolve();tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error);});}
/** One account/workspace/file scope, no bearer tokens. Old demo records migrate only for a REST-validated file. */
export class Journal{
  private constructor(private db:IDBDatabase,private actor:string,private workspaceId:string,private fileId:string){}
  static async open(actor:string,workspaceId:string,fileId:string){
    const request=indexedDB.open('codemesh-rga-v1',3);
    request.onupgradeneeded=()=>{
      const db=request.result;
      if(!db.objectStoreNames.contains('pending-v2'))db.createObjectStore('pending-v2',{keyPath:['actor','workspaceId','fileId','operationId']});
      if(!db.objectStoreNames.contains('baselines-v2'))db.createObjectStore('baselines-v2',{keyPath:['actor','workspaceId','fileId']});
      if(!db.objectStoreNames.contains('clocks-v2'))db.createObjectStore('clocks-v2',{keyPath:['actor','workspaceId','fileId','replica']});
      for(const name of ['pending-v2','baselines-v2','pending'])if(db.objectStoreNames.contains(name)){const store=request.transaction!.objectStore(name);if(!store.indexNames.contains('actor'))store.createIndex('actor','actor');}
    };
    return new Journal(await result(request),actor,workspaceId,fileId);
  }
  private scope(){return[this.actor,this.workspaceId,this.fileId];}
  async load():Promise<{baseline:Baseline|undefined;pending:Pending[]}>{
    const stores=['pending-v2','baselines-v2',...['pending','baselines'].filter(name=>this.db.objectStoreNames.contains(name))];
    const tx=this.db.transaction(stores,'readwrite'),done=complete(tx);void done.catch(()=>{});
    const pendingStore=tx.objectStore('pending-v2'),baselineStore=tx.objectStore('baselines-v2');
    const range=IDBKeyRange.bound([...this.scope(),''],[...this.scope(),'￿']);
    const pending=await result(pendingStore.getAll(range,257)) as Pending[];
    if(pending.length>256)throw Error('Pending quota exceeded. Export retained drafts; no records were deleted.');
    let baseline=await result(baselineStore.get(this.scope())) as Baseline|undefined;
    if(stores.includes('pending')){
      const legacy=await result(tx.objectStore('pending').index('actor').getAll(IDBKeyRange.only(this.actor),5001)) as Omit<Pending,'workspaceId'>[];
      for(const entry of legacy)if(entry.actor===this.actor&&entry.fileId===this.fileId){const migrated={...entry,workspaceId:this.workspaceId};if(!pending.some(item=>item.operationId===entry.operationId)){pendingStore.put(migrated);pending.push(migrated);}tx.objectStore('pending').delete(entry.operationId);}
    }
    if(!baseline&&stores.includes('baselines')){
      const old=await result(tx.objectStore('baselines').get(`${this.actor}/${this.fileId}`)) as {revision:string;state:State}|undefined;
      if(old){baseline={actor:this.actor,workspaceId:this.workspaceId,fileId:this.fileId,revision:old.revision,state:old.state};baselineStore.put(baseline);}
    }
    await done;pending.sort((a,b)=>a.created-b.created||(a.operationId<b.operationId?-1:1));return{baseline,pending};
  }
  async savePending(pending:Pending){
    if(pending.actor!==this.actor||pending.workspaceId!==this.workspaceId||pending.fileId!==this.fileId)throw Error('Pending journal scope mismatch');
    const tx=this.db.transaction(['pending-v2','clocks-v2'],'readwrite'),done=complete(tx);void done.catch(()=>{});
    tx.objectStore('pending-v2').put(pending);tx.objectStore('clocks-v2').put({actor:this.actor,workspaceId:this.workspaceId,fileId:this.fileId,replica:pending.replica,clock:pending.clock});await done;
  }
  async remove(operationId:string){const tx=this.db.transaction('pending-v2','readwrite'),done=complete(tx);void done.catch(()=>{});tx.objectStore('pending-v2').delete([...this.scope(),operationId]);await done;}
  async baseline(revision:string,state:State){
    const tx=this.db.transaction('baselines-v2','readwrite'),done=complete(tx);void done.catch(()=>{});const store=tx.objectStore('baselines-v2');
    const old=await result(store.get(this.scope())) as Baseline|undefined;if(!old||BigInt(old.revision)<=BigInt(revision))store.put({actor:this.actor,workspaceId:this.workspaceId,fileId:this.fileId,revision,state});await done;
  }
  static async exportAccount(actor:string){const journal=await Journal.open(actor,'','');try{return await journal.exportSelf();}finally{journal.close();}}
  private async exportSelf(){
    const names=['pending-v2','baselines-v2','pending','baselines'].filter(name=>this.db.objectStoreNames.contains(name));const tx=this.db.transaction(names,'readonly'),done=complete(tx);void done.catch(()=>{});
    const values:Record<string,unknown>={};
    for(const name of names){const store=tx.objectStore(name);const records=name==='baselines'?await result(store.getAll(IDBKeyRange.bound(`${this.actor}/`,`${this.actor}/\uffff`),5001)):await result(store.index('actor').getAll(IDBKeyRange.only(this.actor),5001));
      if(records.length>5000)throw Error('Too many retained records for this demo export. No records were deleted.');values[name]=records;}
    await done;return{format:'codemesh-local-journal-v1',actor:this.actor,records:values};
  }
  close(){this.db.close();}
}
