import { SequenceDocument,canonicalOps,type Atom,type Batch,type Op } from './replica';
import { Journal,type Pending } from './pending-store';
export class CollaborationProvider {
  committed=new SequenceDocument();revision=0n;visible=new SequenceDocument();readonly=true;status='offline';
  sessionId='';lastError='';lastAck='';baselineReady=false;
  get unacknowledged(){return [...this.pending.values()].filter(p=>!p.ack).length+(this.draft.length?1:0);}
  members: {sessionId:string;userId:string;role:string}[]=[];cursors=new Map<string,{line:number;column:number}>();
  private persisted=new Set<string>();
  get pendingCount(){return this.pending.size+(this.draft.length?1:0);}
  readonly replica=crypto.randomUUID();private clock=0;private pending=new Map<string,Pending>();private draft: Op[]=[];
  private socket?:WebSocket;private stopped=false;private reconnect=0;private retry?:ReturnType<typeof setTimeout>;private flushTimer?:ReturnType<typeof setTimeout>;
  private queued=0;private writes:Promise<void>=Promise.resolve();private inflight?:string;private baseline?:{id:string;revision:string;chunks:number;next:number;atoms:Atom[]};
  private constructor(private journal:Journal|undefined,readonly actor:string,readonly workspaceId:string,readonly fileId:string,private token:string,private change:()=>void,readonly crdtEnabled:boolean){}
  static async open(actor:string,workspaceId:string,file:string,token:string,change:()=>void,crdtEnabled:boolean,signal:AbortSignal){
    const journal=crdtEnabled?await Journal.open(actor,workspaceId,file):undefined;if(signal.aborted){journal?.close();throw new DOMException('Cancelled','AbortError');}
    const provider=new CollaborationProvider(journal,actor,workspaceId,file,token,change,crdtEnabled);
    try{const saved=journal?await journal.load():{baseline:undefined,pending:[]};if(signal.aborted){journal?.close();throw new DOMException('Cancelled','AbortError');}
      if(saved.baseline){provider.committed=new SequenceDocument(saved.baseline.state);provider.revision=BigInt(saved.baseline.revision);}
      for(const pending of saved.pending){provider.pending.set(pending.operationId,pending);provider.persisted.add(pending.operationId);provider.clock=Math.max(provider.clock,pending.clock);}
      provider.overlay();signal.addEventListener('abort',()=>{void provider.close();},{once:true});provider.connect();return provider;
    }catch(error){journal?.close();throw error;}
  }
  private notify(){this.change();}
  private enqueue(work:()=>Promise<void>){this.writes=this.writes.then(work).catch(()=>{this.status='Local persistence/protocol failure; export unsent work';this.lastError='Local state could not be persisted or applied.';this.readonly=true;this.socket?.close(4403,'LOCAL_STATE_FAILURE');this.notify();});return this.writes;}
  private overlay(){let doc=this.committed;let waiting=[...this.pending.values()];
    while(waiting.length){let progress=false;const next:Pending[]=[];for(const pending of waiting){try{doc=doc.apply(pending.batch,this.actor);progress=true;}catch{next.push(pending);}}waiting=next;if(!progress)break;}
    if(this.draft.length)doc=doc.apply({protocolVersion:1,ops:this.draft},this.actor);this.visible=doc;
  }
  local(start:number,end:number,text:string){
    if(this.readonly||!this.crdtEnabled||!this.baselineReady)throw Error('READ_ONLY');
    if(this.pending.size>=256||new TextEncoder().encode(JSON.stringify([...this.pending.values()])).length>8388608)throw Error('PENDING_LIMIT_EXPORT_REQUIRED');
    const edit=this.visible.edit(this.actor,this.replica,this.clock,start,end,text);const changed=this.visible.apply(edit.batch,this.actor);
    this.clock=edit.clock;this.visible=changed;this.draft.push(...edit.batch.ops);this.notify();
    if(!this.flushTimer)this.flushTimer=setTimeout(()=>{this.flushTimer=undefined;void this.flush();},40);
  }
  async flush(){
    if(this.flushTimer){clearTimeout(this.flushTimer);this.flushTimer=undefined;}
    while(this.draft.length){const ops:Op[]=[];
      while(this.draft.length&&ops.length<200){const next=this.draft[0]!;if(ops.length&&new TextEncoder().encode(JSON.stringify([...ops,next])).length>55000)break;ops.push(this.draft.shift()!);}
      if(this.pending.size>=256){this.draft.unshift(...ops);this.status='Pending quota reached; export unsent work';this.notify();return;}
      const pending:Pending={operationId:crypto.randomUUID(),actor:this.actor,workspaceId:this.workspaceId,fileId:this.fileId,replica:this.replica,clock:this.clock,created:Date.now(),batch:{protocolVersion:1,ops}};
      this.pending.set(pending.operationId,pending);await this.enqueue(async()=>{await this.journal!.savePending(pending);this.persisted.add(pending.operationId);});
    }
    this.sendNext();
  }
  private send(value:unknown){if(this.socket?.readyState===WebSocket.OPEN){if(this.socket.bufferedAmount>1048576){this.lastError='Outbound queue limit; reconnect required';this.socket.close(4408,'RESYNC_REQUIRED');return;}this.socket.send(JSON.stringify(value));}}
  private sendNext(){if(this.stopped||!this.crdtEnabled||!this.baselineReady||this.status!=='connected'||this.readonly||this.inflight)return;const pending=[...this.pending.values()].find(p=>{if(p.ack||!this.persisted.has(p.operationId))return false;try{this.committed.apply(p.batch,this.actor);return true;}catch{return false;}});if(!pending)return;this.inflight=pending.operationId;this.send({type:'DOCUMENT_UPDATE',fileId:this.fileId,operationId:pending.operationId,...pending.batch});}
  private connect(){if(this.stopped)return;this.status='connecting';this.notify();
    const url=new URL('/ws/collaboration',location.href);url.protocol=location.protocol==='https:'?'wss:':'ws:';
    const socket=new WebSocket(url);this.socket=socket;
    socket.onopen=()=>{if(this.socket!==socket||this.stopped)return;this.send({type:'AUTH',token:this.token});};
    socket.onmessage=event=>{if(this.stopped||this.socket!==socket)return;
      if(typeof event.data!=='string'||new TextEncoder().encode(event.data).length>65536||this.queued>=128){this.lastError='Inbound queue/frame limit exceeded';socket.close(4408,'RESYNC_REQUIRED');return;}
      try{const message=JSON.parse(event.data);this.queued++;void this.enqueue(async()=>{try{if(!this.stopped&&this.socket===socket)await this.message(message);}finally{this.queued--;}});}catch{this.status='Invalid server message';socket.close();}};
    socket.onclose=event=>{if(this.socket!==socket)return;this.inflight=undefined;this.baseline=undefined;this.members=[];this.cursors.clear();this.sessionId='';if(this.stopped)return;
      this.status=event.code===4401?'Token expired; reopen with a fresh token':event.code===4403?'Access revoked; export unsent work':'offline';this.notify();
      if(event.code===4401||event.code===4403){this.readonly=true;return;}
      const delay=Math.min(30000,500*2**Math.min(this.reconnect++,6))*(0.5+Math.random());this.retry=setTimeout(()=>this.connect(),delay);
    };
  }
  private async retire(){for(const [id,pending]of this.pending){if(pending.ack&&BigInt(pending.ack)<=this.revision){await this.journal!.remove(id);this.pending.delete(id);this.persisted.delete(id);}}}
  private async message(m:any){
    if(m.fileId&&m.fileId!==this.fileId)return;
    switch(m.type){
      case 'AUTH_OK':this.sessionId=m.sessionId;this.notify();this.send({type:'SUBSCRIBE',requestId:crypto.randomUUID(),fileId:this.fileId});break;
      case 'SUBSCRIBED':case 'ROLE_CHANGED':this.readonly=!!m.readOnly||!this.crdtEnabled;if(!this.crdtEnabled)this.status='connected';this.notify();break;
      case 'PRESENCE':this.members=m.members;for(const id of this.cursors.keys())if(!this.members.some(member=>member.sessionId===id))this.cursors.delete(id);this.notify();break;
      case 'AWARENESS':this.cursors.set(m.sessionId,m.cursor);this.notify();break;
      case 'PING':this.send({type:'PONG'});break;
      case 'SYNC_BEGIN':if(!this.crdtEnabled)break;if(!Number.isSafeInteger(m.chunks)||m.chunks<1||m.chunks>300)throw Error('INVALID_SYNC');this.baseline={id:m.syncId,revision:m.revision,chunks:m.chunks,next:0,atoms:[]};break;
      case 'SYNC_STATE':{if(!this.crdtEnabled)break;
        const state=this.baseline;if(!state||state.id!==m.syncId||state.next!==m.chunkIndex||state.revision!==m.revision||!Array.isArray(m.atoms)||state.atoms.length+m.atoms.length>30000)throw Error('INVALID_SYNC');
        state.atoms.push(...m.atoms);state.next++;break;
      }
      case 'SYNC_END':{if(!this.crdtEnabled)break;
        const state=this.baseline;if(!state||state.id!==m.syncId||state.next!==state.chunks)throw Error('INVALID_SYNC');
        this.committed=new SequenceDocument({encoding:'codemesh-rga',protocolVersion:1,atoms:state.atoms});this.revision=BigInt(state.revision);this.baseline=undefined;
        await this.journal!.baseline(String(this.revision),this.committed.state());await this.retire();this.overlay();this.baselineReady=true;this.status='connected';this.reconnect=0;this.notify();this.sendNext();break;
      }
      case 'COMMITTED_UPDATE':{if(!this.crdtEnabled)break;
        const revision=BigInt(m.revision);if(revision<=this.revision)break;
        if(revision!==this.revision+1n){this.send({type:'SYNC_REQUEST',fileId:this.fileId,lastRevision:String(this.revision)});break;}
        this.committed=this.committed.apply({protocolVersion:1,ops:m.ops},m.actor,m.origin==='RESTORE');this.revision=revision;
        await this.journal!.baseline(String(this.revision),this.committed.state());
        const pending=this.pending.get(m.operationId);
        if(pending&&m.actor===this.actor&&canonicalOps(pending.batch.ops)===canonicalOps(m.ops)){await this.journal!.remove(m.operationId);this.pending.delete(m.operationId);this.persisted.delete(m.operationId);if(this.inflight===m.operationId)this.inflight=undefined;}
        await this.retire();this.overlay();this.notify();this.sendNext();break;
      }
      case 'ACK':{if(!this.crdtEnabled)break;this.lastAck=`${m.operationId} @ ${m.revision}`;
        const pending=this.pending.get(m.operationId);if(pending){pending.ack=m.revision;await this.journal!.savePending(pending);}
        this.inflight=undefined;await this.retire();this.overlay();this.notify();this.sendNext();break;
      }
      case 'SYNC_MORE':if(!this.crdtEnabled)break;this.send({type:'SYNC_REQUEST',fileId:this.fileId,lastRevision:String(this.revision)});break;
      case 'SYNC_UPDATES':throw Error('Gateway replay contract differs; expected existing COMMITTED_UPDATE/SYNC_MORE serializer');
      case 'ERROR':{
        this.inflight=undefined;
        if(m.code==='MISSING_DEPENDENCY'){this.send({type:'SYNC_REQUEST',fileId:this.fileId,lastRevision:String(this.revision),baseline:true});break;}
        this.lastError=String(m.code);this.status=`${m.code}; pending work retained for export`;if(['FORBIDDEN','NOT_FOUND','INVALID_UPDATE','LIMIT_EXCEEDED','OPERATION_ID_REUSED'].includes(m.code)){this.readonly=true;this.socket?.close(4403,'UPLOAD_STOPPED');}this.notify();
        if(m.retryable){clearTimeout(this.retry);this.retry=setTimeout(()=>{if(!this.stopped){this.status='connected';this.sendNext();}},1500);}break;
      }
    }
  }
  requestSync(){if(this.crdtEnabled)this.send({type:'SYNC_REQUEST',fileId:this.fileId,lastRevision:String(this.revision),baseline:true});}
  awareness(line:number,column:number){this.send({type:'AWARENESS',fileId:this.fileId,cursor:{line,column}});}
  export(){return this.visible.text();}
  async close(){if(this.stopped)return;this.stopped=true;clearTimeout(this.retry);clearTimeout(this.flushTimer);
    if(this.socket){if(this.socket.readyState===WebSocket.OPEN)this.socket.send(JSON.stringify({type:'UNSUBSCRIBE',fileId:this.fileId}));this.socket.onopen=null;this.socket.onmessage=null;this.socket.onclose=null;this.socket.close();}
    await this.flush();await this.writes;this.journal?.close();}
}
