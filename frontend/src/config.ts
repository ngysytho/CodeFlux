export const features={
  collaboration:import.meta.env.VITE_COLLABORATION_ENABLED==='true',
  crdt:import.meta.env.VITE_COLLABORATION_ENABLED==='true'&&import.meta.env.VITE_CRDT_ENABLED==='true',
  snapshotMutations:import.meta.env.VITE_SNAPSHOT_MUTATIONS_ENABLED==='true',
};
