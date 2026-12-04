import{Navigate,Route,Routes}from 'react-router-dom';
import{useAuth}from './auth/AuthContext';
import{AuthPage}from './pages/AuthPage';
import{WorkspaceList}from './pages/WorkspaceList';
import{WorkspacePage}from './pages/WorkspacePage';
import type{ReactNode}from 'react';
function Protected({children}:{children:ReactNode}){return useAuth().session?<>{children}</>:<Navigate to="/login" replace/>;}
export default function App(){return <Routes><Route path="/login" element={<AuthPage/>}/><Route path="/workspaces" element={<Protected><WorkspaceList/></Protected>}/><Route path="/workspaces/:wid" element={<Protected><WorkspacePage/></Protected>}/><Route path="*" element={<Navigate to="/workspaces" replace/>}/></Routes>;}
