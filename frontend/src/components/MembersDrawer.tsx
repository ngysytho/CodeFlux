import{useState}from 'react';
import{Alert,App as AntApp,Button,Drawer,Form,Input,Popconfirm,Select,Table,Tag,Typography}from 'antd';
import type{RestApi}from '../api/rest';
import type{Member}from '../api/types';
import{errorMessage}from '../api/client';
interface Props{api:RestApi;workspaceId:string;members:Member[];owner:boolean;open:boolean;onClose:()=>void;refresh:()=>Promise<void>;onDenied:()=>void}
export function MembersDrawer({api,workspaceId,members,owner,open,onClose,refresh,onDenied}:Props){
  const[form]=Form.useForm();const[busy,setBusy]=useState(false),[error,setError]=useState('');const{message}=AntApp.useApp();
  async function add(values:{username:string;role:'EDITOR'|'VIEWER'}){if(!owner)return;setBusy(true);setError('');try{await api.addMember(workspaceId,values.username,values.role);form.resetFields();await refresh();}catch(error){setError(errorMessage(error));onDenied();}finally{setBusy(false);}}
  async function change(member:Member,role:'EDITOR'|'VIEWER'){if(!owner)return;setBusy(true);try{await api.changeRole(workspaceId,member.userId,role);await refresh();}catch(error){void message.error(errorMessage(error));onDenied();}finally{setBusy(false);}}
  async function remove(member:Member){if(!owner)return;setBusy(true);try{await api.removeMember(workspaceId,member.userId);await refresh();}catch(error){void message.error(errorMessage(error));onDenied();}finally{setBusy(false);}}
  return <Drawer title="Workspace members" open={open} onClose={onClose} size={640}><Typography.Paragraph type="secondary">The member API exposes user UUIDs and roles, not profile names. Add an existing user by username.</Typography.Paragraph>
    <Table<Member> rowKey="userId" dataSource={members} pagination={{pageSize:20,showSizeChanger:false}} scroll={{x:500}} columns={[
      {title:'User',dataIndex:'userId',render:value=><Typography.Text copyable>{value}</Typography.Text>},
      {title:'Role',render:(_,member)=>member.role==='OWNER'?<Tag color="blue">OWNER</Tag>:owner?<Select value={member.role} disabled={busy} options={[{value:'EDITOR',label:'EDITOR'},{value:'VIEWER',label:'VIEWER'}]} onChange={role=>void change(member,role as 'EDITOR'|'VIEWER')}/>:<Tag>{member.role}</Tag>},
      {title:'',render:(_,member)=>owner&&member.role!=='OWNER'?<Popconfirm title="Remove member?" description="Assignments will be cleared by the backend." onConfirm={()=>remove(member)}><Button danger size="small" disabled={busy}>Remove</Button></Popconfirm>:null},
    ]}/>
    {owner&&<Form form={form} layout="vertical" initialValues={{role:'EDITOR'}} onFinish={add} className="mt-6">{error&&<Alert title={error} type="error" className="mb-4"/>}<Form.Item name="username" label="Existing username" rules={[{required:true,whitespace:true,max:100}]}><Input maxLength={100}/></Form.Item><Form.Item name="role" label="Role" rules={[{required:true}]}><Select options={[{value:'EDITOR',label:'EDITOR'},{value:'VIEWER',label:'VIEWER'}]}/></Form.Item><Button type="primary" htmlType="submit" loading={busy}>Add member</Button></Form>}
  </Drawer>;
}
