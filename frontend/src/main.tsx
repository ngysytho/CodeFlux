import React from 'react';
import{createRoot}from 'react-dom/client';
import{BrowserRouter}from 'react-router-dom';
import{App as AntApp,ConfigProvider}from 'antd';
import App from './App';
import{AuthProvider}from './auth/AuthContext';
import './index.css';
createRoot(document.getElementById('root')!).render(<React.StrictMode><ConfigProvider theme={{cssVar:true,token:{colorPrimary:'#2563eb',borderRadius:6}}}><AntApp><BrowserRouter><AuthProvider><App/></AuthProvider></BrowserRouter></AntApp></ConfigProvider></React.StrictMode>);
