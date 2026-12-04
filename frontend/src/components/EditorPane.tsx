import{useCallback,useEffect,useRef,useState}from 'react';
import{Alert,Button,Empty,Space,Tag,Tooltip,Typography}from 'antd';
import Editor,{loader,type OnMount}from '@monaco-editor/react';
import * as monaco from 'monaco-editor';
import EditorWorker from 'monaco-editor/esm/vs/editor/editor.worker?worker';
import JsonWorker from 'monaco-editor/esm/vs/language/json/json.worker?worker';
import CssWorker from 'monaco-editor/esm/vs/language/css/css.worker?worker';
import HtmlWorker from 'monaco-editor/esm/vs/language/html/html.worker?worker';
import TsWorker from 'monaco-editor/esm/vs/language/typescript/ts.worker?worker';
import{useAuth}from '../auth/AuthContext';
import type{WorkspaceFile}from '../api/types';
import{CollaborationProvider}from '../collaboration/provider';
import{features}from '../config';
import{aborted,errorMessage}from '../api/client';
import{Diagnostics,type DiagnosticsState}from './Diagnostics';
import{HistoryDrawer}from './HistoryDrawer';
(self as typeof self&{MonacoEnvironment:unknown}).MonacoEnvironment={getWorker:(_:unknown,label:string)=>label==='json'?new JsonWorker():['css','scss','less'].includes(label)?new CssWorker():['html','handlebars','razor'].includes(label)?new HtmlWorker():['typescript','javascript'].includes(label)?new TsWorker():new EditorWorker()};
loader.config({monaco});
interface Props{workspaceId:string;file?:WorkspaceFile;editable:boolean;onPending:(count:number)=>void}
const initial:DiagnosticsState={connection:features.collaboration?'Connecting':'Unavailable · integration disabled',sessionId:'',revision:'—',pending:0,unacknowledged:0,lastAck:'',error:'',baselineReady:false,readOnly:true};
export default function EditorPane(props:Props){return props.file?<FileEditor key={`${props.workspaceId}/${props.file.id}`} {...props} file={props.file}/>:<div className="h-full flex flex-col items-center justify-center p-6"><Empty description="Select a file to inspect metadata and open the editor"/><Typography.Paragraph type="secondary" className="mt-4">No document content is assumed before an authorized sync.</Typography.Paragraph></div>;}
function FileEditor({workspaceId,file,editable,onPending}:Props&{file:WorkspaceFile}){
  const{session,api}=useAuth();const[diagnostics,setDiagnostics]=useState<DiagnosticsState>(initial),[history,setHistory]=useState(false),[people,setPeople]=useState<{sessionId:string;userId:string;role:string}[]>([]);
  const provider=useRef<CollaborationProvider|undefined>(undefined),editor=useRef<monaco.editor.IStandaloneCodeEditor|undefined>(undefined),cursor=useRef<monaco.IDisposable|undefined>(undefined),applying=useRef(false),awarenessAt=useRef(0);
  const decorations=useRef<monaco.editor.IEditorDecorationsCollection|undefined>(undefined);
  const canEdit=editable&&features.crdt&&diagnostics.baselineReady&&!diagnostics.readOnly;
  const update=useCallback(()=>{
    const active=provider.current;if(!active)return;
    setDiagnostics({connection:active.status,sessionId:active.sessionId,revision:active.baselineReady?String(active.revision):'—',pending:active.pendingCount,unacknowledged:active.unacknowledged,lastAck:active.lastAck,error:active.lastError,baselineReady:active.baselineReady,readOnly:active.readonly});onPending(active.pendingCount);setPeople([...active.members]);
    const instance=editor.current;if(!instance)return;
    const model=instance.getModel();if(!model)return;
    if(features.crdt){const text=active.visible.text(),old=model.getValue();if(text!==old){
      let start=0;while(start<old.length&&start<text.length&&old[start]===text[start])start++;
      if(start<old.length&&start>0&&old.charCodeAt(start)>=0xdc00&&old.charCodeAt(start)<=0xdfff)start--;
      let endOld=old.length,endNew=text.length;while(endOld>start&&endNew>start&&old[endOld-1]===text[endNew-1]){endOld--;endNew--;}
      if(endOld<old.length&&old.charCodeAt(endOld)>=0xdc00&&old.charCodeAt(endOld)<=0xdfff){endOld++;endNew++;}
      applying.current=true;try{instance.executeEdits('crdt',[{range:monaco.Range.fromPositions(model.getPositionAt(start),model.getPositionAt(endOld)),text:text.slice(start,endNew)}]);}finally{applying.current=false;}
    }}
    decorations.current?.set([...active.cursors].filter(([id])=>id!==active.sessionId).map(([id,position])=>{
      const line=Math.min(model.getLineCount(),Math.max(1,position.line)),column=Math.min(model.getLineMaxColumn(line),Math.max(1,position.column));
      return{range:new monaco.Range(line,column,line,column),options:{beforeContentClassName:'remote-cursor',hoverMessage:{value:`Remote session ${id}`}}};
    }));
  },[onPending]);
  useEffect(()=>{
    let disposed=false;const controller=new AbortController();onPending(0);
    if(features.collaboration&&session){void CollaborationProvider.open(session.profile.id,workspaceId,file.id,session.token,()=>{if(!disposed)update();},features.crdt,controller.signal).then(active=>{if(disposed){void active.close();return;}provider.current=active;update();}).catch(error=>{if(!aborted(error)&&!disposed)setDiagnostics({...initial,connection:'Unavailable',error:errorMessage(error)});});}
    return()=>{disposed=true;controller.abort();provider.current=undefined;cursor.current?.dispose();decorations.current?.clear();onPending(0);};
  },[session?.token,session?.profile.id,workspaceId,file.id,onPending,update]);
  const mount:OnMount=instance=>{editor.current=instance;decorations.current=instance.createDecorationsCollection();cursor.current=instance.onDidChangeCursorPosition(event=>{if(Date.now()-awarenessAt.current>=200){awarenessAt.current=Date.now();provider.current?.awareness(event.position.lineNumber,event.position.column);}});update();};
  function exportLocal(){const active=provider.current;if(!active)return;const url=URL.createObjectURL(new Blob([active.export()],{type:'text/plain;charset=utf-8'}));const link=document.createElement('a');link.href=url;link.download=file.name;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}
  function change(_value:string|undefined,event:monaco.editor.IModelContentChangedEvent){if(applying.current||!provider.current||!canEdit)return;try{for(const delta of [...event.changes].sort((a,b)=>b.rangeOffset-a.rangeOffset))provider.current.local(delta.rangeOffset,delta.rangeOffset+delta.rangeLength,delta.text);}catch(error){provider.current.lastError=errorMessage(error);update();}}
  return <section className="flex flex-col h-full min-h-0"><div className="flex justify-between items-center gap-3 p-3 flex-wrap"><Space wrap><Typography.Text strong>{file.name}</Typography.Text><Tag>{canEdit?'Editor':'Read-only'}</Tag></Space><Space wrap><Button onClick={()=>setHistory(true)}>History</Button><Button onClick={exportLocal} disabled={!features.crdt||!provider.current||(!diagnostics.baselineReady&&diagnostics.pending===0)}>Export local text</Button><Tooltip title="Execution engine is not integrated"><Button disabled>Run later</Button></Tooltip></Space></div>
    {!diagnostics.baselineReady&&<Alert type="info" showIcon title={features.crdt?'Waiting for a real authorized CRDT baseline. Editing remains disabled.':'Document editing unavailable. Enable real collaboration only when the Java gateway is available.'} className="mx-3 mb-3"/>}
    <div className="min-h-80 flex-1"><Editor key={file.id} path={`codemesh:///${workspaceId}/${file.id}`} language={file.language||'plaintext'} defaultValue="" onMount={mount} onChange={change} keepCurrentModel={false} saveViewState={false} options={{readOnly:!canEdit,automaticLayout:true,minimap:{enabled:false},fontSize:14,scrollBeyondLastLine:false,unicodeHighlight:{ambiguousCharacters:false},wordWrap:'off'}}/></div>
    <div className="px-3 py-2 flex flex-wrap gap-2"><Typography.Text type="secondary">Connected users:</Typography.Text>{people.length?people.map(person=><Tag key={person.sessionId}>{person.userId.slice(0,8)} · {person.role}</Tag>):<Typography.Text type="secondary">No presence received</Typography.Text>}</div>
    <Diagnostics state={diagnostics}/><HistoryDrawer api={api} fileId={file.id} open={history} onClose={()=>setHistory(false)} canMutate={canEdit&&diagnostics.pending===0} revision={diagnostics.revision} onResync={()=>provider.current?.requestSync()}/>
  </section>;
}
