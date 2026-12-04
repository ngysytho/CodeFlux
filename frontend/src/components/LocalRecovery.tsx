import{useState}from 'react';
import{App as AntApp,Button,Tooltip}from 'antd';
import{Journal}from '../collaboration/pending-store';
import{errorMessage}from '../api/client';
export function LocalRecovery({actor}:{actor:string}){
  const[busy,setBusy]=useState(false);const{message}=AntApp.useApp();
  async function download(){setBusy(true);try{const data=await Journal.exportAccount(actor);const url=URL.createObjectURL(new Blob([JSON.stringify(data,null,2)],{type:'application/json'}));const link=document.createElement('a');link.href=url;link.download='codemesh-private-local-journal.json';link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}catch(error){void message.error(errorMessage(error));}finally{setBusy(false);}}
  return <Tooltip title="Export only this account’s retained local CRDT journal. This does not upload or restore remote files."><Button loading={busy} onClick={()=>void download()}>Export retained drafts</Button></Tooltip>;
}
