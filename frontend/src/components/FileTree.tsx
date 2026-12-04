import{useEffect,useMemo,useState}from 'react';
import{Alert,App as AntApp,Button,Empty,Form,Input,Modal,Popconfirm,Select,Space,Tree,Typography}from 'antd';
import type{DataNode}from 'antd/es/tree';
import type{RestApi}from '../api/rest';
import type{FileWrite,Member,WorkspaceFile}from '../api/types';
import{errorMessage}from '../api/client';
interface Props{api:RestApi;workspaceId:string;files:WorkspaceFile[];members:Member[];editable:boolean;onOpen:(file:WorkspaceFile)=>void;onChanged:()=>Promise<void>;onDenied:()=>void}
export function FileTree({api,workspaceId,files,members,editable,onOpen,onChanged,onDenied}:Props){
  const[focus,setFocus]=useState<string>(),[editing,setEditing]=useState<WorkspaceFile|'FILE'|'FOLDER'|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState('');const[form]=Form.useForm();const{message}=AntApp.useApp();
  const selected=files.find(file=>file.id===focus);
  useEffect(()=>{if(focus&&!files.some(file=>file.id===focus))setFocus(undefined);},[files,focus]);
  const tree=useMemo(()=>{
    const nodes=new Map<string,DataNode>();for(const file of files)nodes.set(file.id,{key:file.id,title:file.name,isLeaf:file.type==='FILE',children:[]});const roots:DataNode[]=[];
    for(const file of files){const node=nodes.get(file.id)!;if(file.parentId&&nodes.has(file.parentId))nodes.get(file.parentId)!.children!.push(node);else roots.push(node);}return roots;
  },[files]);
  const folders=useMemo(()=>{
    const blocked=new Set<string>();if(editing&&typeof editing==='object'&&editing.type==='FOLDER'){blocked.add(editing.id);let changed=true;while(changed){changed=false;for(const file of files)if(file.parentId&&blocked.has(file.parentId)&&!blocked.has(file.id)){blocked.add(file.id);changed=true;}}}
    return files.filter(file=>file.type==='FOLDER'&&!blocked.has(file.id)).map(file=>({value:file.id,label:file.name+' · '+file.id.slice(0,8)}));
  },[files,editing]);
  function open(value:WorkspaceFile|'FILE'|'FOLDER'){
    setEditing(value);setError('');form.setFieldsValue(typeof value==='object'?{name:value.name,parentId:value.parentId??undefined,language:value.language??undefined,assignedTo:value.assignedTo??undefined}:{name:'',parentId:selected?.type==='FOLDER'?selected.id:selected?.parentId??undefined,language:undefined,assignedTo:undefined});
  }
  async function save(values:{name:string;parentId?:string;language?:string;assignedTo?:string}){if(!editing||!editable)return;setBusy(true);setError('');const type=typeof editing==='object'?editing.type:editing;
    const body:FileWrite={name:values.name,parentId:values.parentId??null,language:type==='FOLDER'?null:values.language?.trim()||null,assignedTo:values.assignedTo??null};
    try{if(typeof editing==='object')await api.updateFile(editing.id,body);else await api.createFile(workspaceId,{...body,type});setEditing(null);await onChanged();}
    catch(error){setError(errorMessage(error));onDenied();}finally{setBusy(false);}
  }
  async function remove(){if(!selected||!editable)return;setBusy(true);try{await api.deleteFile(selected.id);setFocus(undefined);await onChanged();}catch(error){void message.error(errorMessage(error));onDenied();}finally{setBusy(false);}}
  return <section className="h-full flex flex-col gap-3"><div className="flex justify-between items-center"><Typography.Text strong>Files</Typography.Text><Button size="small" onClick={()=>void onChanged()}>Refresh</Button></div><Space wrap><Button size="small" disabled={!editable} onClick={()=>open('FILE')}>+ File</Button><Button size="small" disabled={!editable} onClick={()=>open('FOLDER')}>+ Folder</Button></Space>
    <div className="overflow-auto flex-1">{tree.length?<Tree blockNode treeData={tree} selectedKeys={focus?[focus]:[]} onSelect={keys=>{const id=String(keys[0]??'');setFocus(id||undefined);const file=files.find(file=>file.id===id);if(file?.type==='FILE')onOpen(file);}}/>:<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No files or folders"/>}</div>
    {selected&&<div className="border-t border-slate-200 pt-3"><Typography.Paragraph ellipsis={{rows:2}}>{selected.name}</Typography.Paragraph><Space wrap><Button size="small" disabled={!editable} onClick={()=>open(selected)}>Edit metadata</Button><Popconfirm title={selected.type==='FOLDER'?'Delete folder?':'Delete file?'} description="Non-empty folders are rejected. Export unsent edits first." onConfirm={remove}><Button size="small" danger disabled={!editable||busy}>Delete</Button></Popconfirm></Space></div>}
    <Modal title={typeof editing==='object'&&editing?'Edit metadata':`Create ${editing==='FOLDER'?'folder':'file'}`} open={editing!==null} onCancel={()=>setEditing(null)} onOk={()=>form.submit()} confirmLoading={busy} okButtonProps={{disabled:!editable}} forceRender><Form form={form} layout="vertical" onFinish={save} disabled={!editable}>{error&&<Alert className="mb-4" type="error" title={error}/>}
      <Form.Item name="name" label="Name" rules={[{required:true,whitespace:true,max:255},{validator:(_,value)=>!value||(!/[\/\\\u0000-\u001f\u007f]/.test(value)&&!value.includes('..')&&value!=='.')?Promise.resolve():Promise.reject(Error('No separators, control characters or traversal sequences.'))}]}><Input maxLength={255}/></Form.Item>
      <Form.Item name="parentId" label="Parent folder"><Select allowClear placeholder="Workspace root" options={folders} showSearch optionFilterProp="label"/></Form.Item>
      {(editing==='FILE'||typeof editing==='object'&&editing?.type==='FILE')&&<Form.Item name="language" label="Language" rules={[{max:20}]}><Input placeholder="python, java, typescript…" maxLength={20}/></Form.Item>}
      <Form.Item name="assignedTo" label="Assignee"><Select allowClear placeholder="Unassigned" options={members.map(member=>({value:member.userId,label:member.userId+' · '+member.role}))} showSearch optionFilterProp="label"/></Form.Item>
    </Form></Modal></section>;
}
