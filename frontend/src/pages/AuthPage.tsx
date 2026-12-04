import{useState}from 'react';
import{Alert,Button,Card,Form,Input,Segmented,Typography}from 'antd';
import{Navigate,useNavigate}from 'react-router-dom';
import{useAuth}from '../auth/AuthContext';
import{errorMessage}from '../api/client';
export function AuthPage(){
  const auth=useAuth(),navigate=useNavigate();const[mode,setMode]=useState<'login'|'register'>('login'),[busy,setBusy]=useState(false),[error,setError]=useState('');const[form]=Form.useForm();
  if(auth.session)return <Navigate to="/workspaces" replace/>;
  async function submit(values:{username?:string;email:string;password:string}){setBusy(true);setError('');try{if(mode==='register')await auth.register(values.username!,values.email,values.password);else await auth.login(values.email,values.password);form.resetFields(['password']);navigate('/workspaces',{replace:true});}catch(error){setError(errorMessage(error));}finally{setBusy(false);}}
  return <main className="min-h-screen flex items-center justify-center p-6"><Card className="w-full max-w-md"><Typography.Title level={2}>CodeMesh</Typography.Title><Typography.Paragraph type="secondary">Backend demo · sign in to your workspaces</Typography.Paragraph><Segmented block value={mode} options={[{label:'Sign in',value:'login'},{label:'Register',value:'register'}]} onChange={value=>{setMode(value as typeof mode);setError('');form.resetFields();}}/>
    {error&&<Alert className="mt-4" type="error" showIcon title={error}/>}
    <Form form={form} layout="vertical" onFinish={submit} className="mt-5" autoComplete="off">
      {mode==='register'&&<Form.Item name="username" label="Username" rules={[{required:true,max:100},{validator:(_,value)=>!value||/^[a-z0-9_.-]+$/.test(value.trim().toLowerCase())?Promise.resolve():Promise.reject(Error('Use letters, numbers, underscore, dot or hyphen.'))}]}><Input autoComplete="username"/></Form.Item>}
      <Form.Item name="email" label="Email" rules={[{required:true,type:'email',max:255}]}><Input autoComplete="email"/></Form.Item>
      <Form.Item name="password" label="Password" rules={[{required:true,min:mode==='register'?8:1},{validator:(_,value)=>!value||new TextEncoder().encode(value).length<=72?Promise.resolve():Promise.reject(Error('Maximum 72 UTF-8 bytes.'))}]}><Input.Password autoComplete={mode==='register'?'new-password':'current-password'}/></Form.Item>
      <Button htmlType="submit" type="primary" loading={busy} block>{mode==='register'?'Create account':'Sign in'}</Button>
    </Form><Typography.Text type="secondary">Tokens stay in memory; refresh requires sign-in.</Typography.Text></Card></main>;
}
