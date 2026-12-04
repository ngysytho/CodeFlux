import{lazy,Suspense,useCallback,useEffect,useRef,useState}from 'react';
import{Alert,App as AntApp,Button,Form,Input,Layout,Modal,Popconfirm,Result,Space,Spin,Tag,Tooltip,Typography,theme}from 'antd';
import{Link,Navigate,useParams}from 'react-router-dom';
import{useAuth}from '../auth/AuthContext';
import{ApiError,aborted,errorMessage}from '../api/client';
import{uuidPattern,type Member,type Workspace,type WorkspaceFile}from '../api/types';
import{FileTree}from '../components/FileTree';
import{MembersDrawer}from '../components/MembersDrawer';
import{TasksDrawer}from '../components/TasksDrawer';
const EditorPane=lazy(()=>import('../components/EditorPane'));
export function WorkspacePage(){const{wid}=useParams();return wid&&uuidPattern.test(wid)?<WorkspaceScreen key={wid} wid={wid}/>:<Navigate to="/workspaces" replace/>;}
function WorkspaceScreen({wid}:{wid:string}){
  const{session,api,logout}=useAuth();const{token}=theme.useToken();const{message}=AntApp.useApp();
  const[workspace,setWorkspace]=useState<Workspace>(),[members,setMembers]=useState<Member[]>([]),[files,setFiles]=useState<WorkspaceFile[]>([]),[selected,setSelected]=useState<WorkspaceFile>(),[error,setError]=useState(''),[loading,setLoading]=useState(true),[pending,setPending]=useState(0);
  const[membersOpen,setMembersOpen]=useState(false),[tasksOpen,setTasksOpen]=useState(false),[editing,setEditing]=useState(false),[saving,setSaving]=useState(false),[formError,setFormError]=useState('');const[form]=Form.useForm();
  const request=useRef<AbortController|undefined>(undefined),generation=useRef(0),selectionRequest=useRef<AbortController|undefined>(undefined);
  const role=members.find(member=>member.userId===session?.profile.id)?.role,active=workspace?.status==='ACTIVE',editable=!!active&&(role==='OWNER'||role==='EDITOR'),owner=!!active&&role==='OWNER';
  const refresh=useCallback(async()=>{
    request.current?.abort();const controller=new AbortController();request.current=controller;const attempt=++generation.current;setError('');
    try{const[data,people,nodes]=await Promise.all([api.workspace(wid,controller.signal),api.members(wid,controller.signal),api.files(wid,controller.signal)]);
      if(controller.signal.aborted||attempt!==generation.current)return;if(data.id!==wid||nodes.some(file=>file.workspaceId!==wid))throw new ApiError(0,'SCOPE_MISMATCH','Workspace response scope mismatch');
      setWorkspace(data);setMembers(people);setFiles([...new Map(nodes.map(file=>[file.id,file])).values()]);setSelected(current=>current?nodes.find(file=>file.id===current.id):undefined);
    }catch(error){if(!aborted(error)&&attempt===generation.current){setError(errorMessage(error));setWorkspace(undefined);setMembers([]);setFiles([]);setSelected(undefined);setMembersOpen(false);setTasksOpen(false);}}
    finally{if(!controller.signal.aborted&&attempt===generation.current)setLoading(false);}
  },[api,wid]);
  useEffect(()=>{setLoading(true);void refresh();return()=>{request.current?.abort();selectionRequest.current?.abort();};},[refresh]);
  useEffect(()=>{if(!pending)return;const handler=(event:BeforeUnloadEvent)=>{event.preventDefault();event.returnValue='';};window.addEventListener('beforeunload',handler);return()=>window.removeEventListener('beforeunload',handler);},[pending]);
  const denied=useCallback(()=>{void refresh();},[refresh]);
  async function openFile(file:WorkspaceFile){selectionRequest.current?.abort();const controller=new AbortController();selectionRequest.current=controller;
    try{const actual=await api.file(file.id,controller.signal);if(controller.signal.aborted)return;if(actual.workspaceId!==wid)throw new ApiError(404,'NOT_FOUND','File does not belong to this workspace');setSelected(actual);}
    catch(error){if(!aborted(error)){setSelected(undefined);void message.error(errorMessage(error));void refresh();}}
  }
  async function save(values:{name:string;description?:string}){if(!owner)return;setSaving(true);setFormError('');try{await api.updateWorkspace(wid,{name:values.name.trim(),description:values.description?.trim()||null});setEditing(false);await refresh();}catch(error){setFormError(errorMessage(error));void refresh();}finally{setSaving(false);}}
  async function archive(){if(!owner)return;try{await api.archiveWorkspace(wid);await refresh();}catch(error){void message.error(errorMessage(error));void refresh();}}
  if(loading)return <main className="min-h-screen grid place-items-center"><Spin tip="Loading workspace"><div className="p-16"/></Spin></main>;
  if(!workspace)return <Result status="warning" title="Workspace unavailable" subTitle={error||'No workspace data returned'} extra={<Space><Link to="/workspaces"><Button>Workspaces</Button></Link><Button onClick={()=>void refresh()}>Retry</Button></Space>}/>;
  return <Layout className="workspace-shell"><Layout.Header style={{background:token.colorBgContainer,height:'auto',lineHeight:'normal',padding:16,borderBottom:`1px solid ${token.colorBorderSecondary}`}}><div className="flex items-center justify-between gap-3 flex-wrap"><Space wrap><Link to="/workspaces">CodeMesh</Link><Typography.Text strong>{workspace.name}</Typography.Text><Tag color={active?'blue':'default'}>{workspace.status}</Tag><Tag>{role??'No membership'}</Tag></Space><Space wrap><Button onClick={()=>setMembersOpen(true)}>Members</Button><Button onClick={()=>setTasksOpen(true)}>Tasks</Button><Tooltip title="AI and execution engines are not integrated"><Button disabled>AI later</Button></Tooltip>{owner&&<><Button onClick={()=>{setEditing(true);setFormError('');form.setFieldsValue(workspace);}}>Workspace settings</Button><Popconfirm title="Archive workspace?" description="All future mutations become unavailable." onConfirm={archive}><Button danger>Archive</Button></Popconfirm></>}<Popconfirm title="Sign out?" description="Pending edits are retained locally, scoped to your account." onConfirm={logout}><Button>Sign out</Button></Popconfirm></Space></div></Layout.Header>
    {!active&&<Alert type="info" showIcon title="Archived workspace — reads remain available; mutations are disabled."/>}
    <Layout className="min-h-0 flex-1"><Layout.Sider theme="light" width={280} breakpoint="lg" collapsedWidth={0} style={{borderRight:`1px solid ${token.colorBorderSecondary}`}}><div className="h-full p-3"><FileTree api={api} workspaceId={wid} files={files} members={members} editable={editable} onOpen={file=>void openFile(file)} onChanged={refresh} onDenied={denied}/></div></Layout.Sider><Layout.Content style={{background:token.colorBgContainer,minWidth:0}}><Suspense fallback={<div className="p-12"><Spin/></div>}><EditorPane workspaceId={wid} file={selected} editable={editable} onPending={setPending}/></Suspense></Layout.Content></Layout>
    <MembersDrawer api={api} workspaceId={wid} members={members} owner={owner} open={membersOpen} onClose={()=>setMembersOpen(false)} refresh={refresh} onDenied={denied}/><TasksDrawer api={api} workspaceId={wid} members={members} files={files} editable={editable} open={tasksOpen} onClose={()=>setTasksOpen(false)} onDenied={denied}/>
    <Modal title="Workspace settings" open={editing} onCancel={()=>setEditing(false)} onOk={()=>form.submit()} confirmLoading={saving} okButtonProps={{disabled:!owner}} forceRender><Form form={form} layout="vertical" onFinish={save} disabled={!owner}>{formError&&<Alert title={formError} type="error" className="mb-4"/>}<Form.Item name="name" label="Name" rules={[{required:true,whitespace:true,max:150}]}><Input maxLength={150}/></Form.Item><Form.Item name="description" label="Description" rules={[{max:10000}]}><Input.TextArea maxLength={10000}/></Form.Item></Form></Modal>
  </Layout>;
}
