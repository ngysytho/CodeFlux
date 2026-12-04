import{Alert,Descriptions,Tag}from 'antd';
export interface DiagnosticsState{connection:string;sessionId:string;revision:string;pending:number;unacknowledged:number;lastAck:string;error:string;baselineReady:boolean;readOnly:boolean}
export function Diagnostics({state}:{state:DiagnosticsState}){
  return <section className="p-3"><div className="flex gap-2 flex-wrap mb-2"><Tag>{state.connection}</Tag><Tag color={state.baselineReady?'blue':'default'}>{state.baselineReady?'Authorized baseline received':'No authorized document baseline'}</Tag><Tag>{state.readOnly?'Read-only':'Editable replica'}</Tag></div>
    <Descriptions size="small" column={{xs:1,sm:2,lg:4}} items={[{key:'session',label:'Session',children:state.sessionId||'—'},{key:'revision',label:'Contiguous revision',children:state.revision},{key:'pending',label:'Pending overlay',children:state.pending},{key:'unacked',label:'Awaiting durable ACK',children:state.unacknowledged},{key:'ack',label:'Last ACK',children:state.lastAck||'None'}]}/>
    {state.error&&<Alert showIcon type="warning" className="mt-2" title={state.error}/>}
  </section>;
}
