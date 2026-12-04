import{ApiClient,resourceId as id}from './client';
import type{Workspace,Member,WorkspaceFile,FileWrite,Task,TaskWrite,TaskStatus,Page,Snapshot,Role}from './types';
export class RestApi extends ApiClient{
  workspaces=(page=0,signal?:AbortSignal)=>this.get<Page<Workspace>>(`/workspaces?page=${page}&size=20`,signal);
  workspace=(wid:string,signal?:AbortSignal)=>this.get<Workspace>(`/workspaces/${id(wid)}`,signal);
  createWorkspace=(body:{name:string;description:string|null})=>this.request<Workspace>('POST','/workspaces',body);
  updateWorkspace=(wid:string,body:{name:string;description:string|null})=>this.request<Workspace>('PATCH',`/workspaces/${id(wid)}`,body);
  archiveWorkspace=(wid:string)=>this.request<void>('DELETE',`/workspaces/${id(wid)}`);
  members=(wid:string,signal?:AbortSignal)=>this.all<Member>(`/workspaces/${id(wid)}/members`,signal);
  addMember=(wid:string,username:string,role:Exclude<Role,'OWNER'>)=>this.request<Member>('POST',`/workspaces/${id(wid)}/members`,{username,role});
  changeRole=(wid:string,uid:string,role:Exclude<Role,'OWNER'>)=>this.request<Member>('PATCH',`/workspaces/${id(wid)}/members/${id(uid)}`,{role});
  removeMember=(wid:string,uid:string)=>this.request<void>('DELETE',`/workspaces/${id(wid)}/members/${id(uid)}`);
  files=(wid:string,signal?:AbortSignal)=>this.all<WorkspaceFile>(`/workspaces/${id(wid)}/files`,signal);
  file=(fid:string,signal?:AbortSignal)=>this.get<WorkspaceFile>(`/files/${id(fid)}`,signal);
  createFile=(wid:string,body:FileWrite&{type:'FILE'|'FOLDER'})=>this.request<WorkspaceFile>('POST',`/workspaces/${id(wid)}/files`,body);
  updateFile=(fid:string,body:FileWrite)=>this.request<WorkspaceFile>('PATCH',`/files/${id(fid)}`,body);
  deleteFile=(fid:string)=>this.request<void>('DELETE',`/files/${id(fid)}`);
  tasks=(wid:string,page=0,status?:TaskStatus,signal?:AbortSignal)=>this.get<Page<Task>>(`/workspaces/${id(wid)}/tasks?page=${page}&size=20${status?`&status=${status}`:''}`,signal);
  task=(tid:string,signal?:AbortSignal)=>this.get<Task>(`/tasks/${id(tid)}`,signal);
  createTask=(wid:string,body:TaskWrite)=>this.request<Task>('POST',`/workspaces/${id(wid)}/tasks`,body);
  updateTask=(tid:string,body:TaskWrite)=>this.request<Task>('PATCH',`/tasks/${id(tid)}`,body);
  deleteTask=(tid:string)=>this.request<void>('DELETE',`/tasks/${id(tid)}`);
  snapshots=(fid:string,page=0,signal?:AbortSignal)=>this.get<Page<Snapshot>>(`/files/${id(fid)}/snapshots?page=${page}&size=20`,signal);
  snapshot=(fid:string,label:string)=>this.request<Snapshot>('POST',`/files/${id(fid)}/snapshots`,{label});
  restore=(fid:string,sid:string,expectedRevision:string,operationId:string)=>this.request<{fileId:string;operationId:string;revision:string;duplicate:boolean}>('POST',`/files/${id(fid)}/snapshots/${id(sid)}/restore`,{expectedRevision,operationId});
}
