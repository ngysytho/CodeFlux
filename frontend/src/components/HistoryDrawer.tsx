import{useEffect,useRef,useState}from 'react';
import{Alert,App as AntApp,Button,Drawer,Empty,Input,List,Pagination,Popconfirm,Space,Typography}from 'antd';
import type{RestApi}from '../api/rest';
import type{Page,Snapshot}from '../api/types';
import{ApiError,aborted,errorMessage}from '../api/client';
import{features}from '../config';
interface Props{api:RestApi;fileId:string;open:boolean;onClose:()=>void;canMutate:boolean;revision:string;onResync:()=>void}
export function HistoryDrawer({api,fileId,open,onClose,canMutate,revision,onResync}:Props){
  const[page,setPage]=useState(0),[version,setVersion]=useState(0),[data,setData]=useState<Page<Snapshot>>(),[label,setLabel]=useState(''),[error,setError]=useState(''),[busy,setBusy]=useState(false);const{message}=AntApp.useApp();const retry=useRef<{snapshot:string;expectedRevision:string;operationId:string}|undefined>(undefined);
  useEffect(()=>{if(!open)return;const controller=new AbortController();setError('');setData(undefined);api.snapshots(fileId,page,controller.signal).then(result=>{if(!controller.signal.aborted)setData(result);}).catch(error=>{if(!aborted(error))setError(errorMessage(error));});return()=>controller.abort();},[api,fileId,page,version,open]);
  async function create(){if(!canMutate||!features.snapshotMutations)return;setBusy(true);setError('');try{await api.snapshot(fileId,label.trim());setLabel('');setPage(0);setVersion(n=>n+1);void message.success('Committed snapshot created');}catch(error){setError(errorMessage(error));}finally{setBusy(false);}}
  async function restore(snapshot:Snapshot){if(!canMutate||!features.snapshotMutations)return;setBusy(true);setError('');if(retry.current?.snapshot!==snapshot.id)retry.current={snapshot:snapshot.id,expectedRevision:revision,operationId:crypto.randomUUID()};const operation=retry.current!;
    try{const result=await api.restore(fileId,snapshot.id,operation.expectedRevision,operation.operationId);retry.current=undefined;void message.success(`Restore committed at revision ${result.revision}`);onResync();}
    catch(error){setError(errorMessage(error));if(error instanceof ApiError&&error.code==='STALE_REVISION')retry.current=undefined;}finally{setBusy(false);}}
  return <Drawer title="Committed snapshot history" open={open} onClose={onClose} size={560}><Typography.Paragraph type="secondary">Restore creates a new CRDT edit. Previously offline edits may still merge later.</Typography.Paragraph>
    {!features.snapshotMutations&&<Alert type="info" title="Snapshot mutation integration is disabled. History uses the real read API." className="mb-4"/>}
    {error&&<Alert className="mb-4" type="error" title={error} action={<Button onClick={onResync}>Resync</Button>}/>}
    {features.snapshotMutations&&<Space.Compact className="w-full mb-4"><Input value={label} maxLength={150} placeholder="Snapshot name" onChange={event=>setLabel(event.target.value)} disabled={!canMutate}/><Button disabled={!canMutate||!label.trim()} loading={busy} onClick={()=>void create()}>Save committed text</Button></Space.Compact>}
    <List dataSource={data?.content??[]} loading={open&&!data&&!error} locale={{emptyText:<Empty description="No snapshots returned by the backend"/>}} renderItem={snapshot=><List.Item actions={features.snapshotMutations?[<Popconfirm key="restore" title="Restore as a new edit?" description="The server will reject a stale expected revision." onConfirm={()=>restore(snapshot)} disabled={!canMutate}><Button disabled={!canMutate||busy}>Restore</Button></Popconfirm>]:[]}><List.Item.Meta title={snapshot.label} description={`Revision ${snapshot.revision} · ${new Date(snapshot.createdAt).toLocaleString()}`}/></List.Item>}/>
    <Pagination current={page+1} pageSize={20} total={data?.totalElements??0} showSizeChanger={false} onChange={value=>setPage(value-1)}/>
  </Drawer>;
}
