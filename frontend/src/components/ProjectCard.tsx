import React from 'react';
import { Card, Tag, Tooltip, Button } from 'antd';
import {
  DeleteOutlined,
  FileZipOutlined,
  NodeIndexOutlined,
  ApartmentOutlined,
  AppstoreOutlined,
  ClockCircleOutlined,
} from '@ant-design/icons';
import type { Project } from '../types';

const GRADIENT_HEADER: React.CSSProperties = {
  height: 6,
  background: 'linear-gradient(135deg, #3b82f6 0%, #8b5cf6 50%, #06b6d4 100%)',
  borderRadius: '8px 8px 0 0',
};

const LAYER_COLORS: Record<string, string> = {
  dex: '#3b82f6',
  native: '#8b5cf6',
  manifest: '#10b981',
  smali: '#3b82f6',
  external: '#6b7280',
};

const TYPE_COLORS: Record<string, string> = {
  SmaliMethod: '#3b82f6',
  SmaliClass: '#6366f1',
  SmaliField: '#06b6d4',
  NativeExport: '#8b5cf6',
  NativeImport: '#a78bfa',
  ManifestEntry: '#10b981',
  StringConst: '#f59e0b',
  IntentFilter: '#ef4444',
};

function relativeTime(iso: string): string {
  try {
    const diff = Date.now() - new Date(iso).getTime();
    const mins = Math.floor(diff / 60000);
    if (mins < 1) return 'just now';
    if (mins < 60) return `${mins}m ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours}h ago`;
    const days = Math.floor(hours / 24);
    if (days < 30) return `${days}d ago`;
    const months = Math.floor(days / 30);
    return `${months}mo ago`;
  } catch {
    return iso;
  }
}

function formatNumber(n: number): string {
  if (n >= 1000000) return (n / 1000000).toFixed(1) + 'M';
  if (n >= 1000) return (n / 1000).toFixed(1) + 'K';
  return String(n);
}

interface ProjectCardProps {
  project: Project;
  onClick: () => void;
  onDelete: (e: React.MouseEvent) => void;
}

const ProjectCard: React.FC<ProjectCardProps> = ({ project, onClick, onDelete }) => {
  const topTypes = (project.nodesByType ?? [])
    .sort((a, b) => b.count - a.count)
    .slice(0, 4);

  const maxTypeCount = topTypes.length > 0 ? topTypes[0].count : 1;
  const typeCount = (project.nodesByType ?? []).length;

  return (
    <Card
      hoverable
      onClick={onClick}
      style={{
        borderRadius: 8,
        border: '1px solid #e2e8f0',
        overflow: 'hidden',
        height: '100%',
        transition: 'box-shadow 0.2s, border-color 0.2s',
      }}
      styles={{ body: { padding: 0 } }}
      onMouseEnter={(e) => {
        e.currentTarget.style.boxShadow = '0 8px 24px rgba(0,0,0,0.08)';
        e.currentTarget.style.borderColor = '#3b82f6';
      }}
      onMouseLeave={(e) => {
        e.currentTarget.style.boxShadow = 'none';
        e.currentTarget.style.borderColor = '#e2e8f0';
      }}
    >
      <div style={GRADIENT_HEADER} />

      <div style={{ padding: '16px 20px 20px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 4 }}>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontSize: 16, fontWeight: 700, color: '#1e293b', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {project.name}
            </div>
          </div>
          <Button
            type="text"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={onDelete}
            style={{ marginLeft: 8, flexShrink: 0 }}
          />
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 4, marginBottom: 14 }}>
          <FileZipOutlined style={{ color: '#94a3b8', fontSize: 12 }} />
          <span style={{ fontSize: 12, color: '#64748b', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {project.apkName || 'N/A'}
          </span>
        </div>

        <div style={{ display: 'flex', gap: 16, marginBottom: 14 }}>
          <Tooltip title="Total Nodes">
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <NodeIndexOutlined style={{ color: '#3b82f6', fontSize: 14 }} />
              <span style={{ fontSize: 15, fontWeight: 700, color: '#3b82f6' }}>{formatNumber(project.nodeCount ?? 0)}</span>
              <span style={{ fontSize: 11, color: '#94a3b8' }}>nodes</span>
            </div>
          </Tooltip>
          <Tooltip title="Total Edges">
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <ApartmentOutlined style={{ color: '#06b6d4', fontSize: 14 }} />
              <span style={{ fontSize: 15, fontWeight: 700, color: '#06b6d4' }}>{formatNumber(project.edgeCount ?? 0)}</span>
              <span style={{ fontSize: 11, color: '#94a3b8' }}>edges</span>
            </div>
          </Tooltip>
          {typeCount > 0 && (
            <Tooltip title="Node Types">
              <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                <AppstoreOutlined style={{ color: '#8b5cf6', fontSize: 14 }} />
                <span style={{ fontSize: 15, fontWeight: 700, color: '#8b5cf6' }}>{typeCount}</span>
                <span style={{ fontSize: 11, color: '#94a3b8' }}>types</span>
              </div>
            </Tooltip>
          )}
        </div>

        {topTypes.length > 0 && (
          <div style={{ marginBottom: 14 }}>
            {topTypes.map((t) => {
              const color = TYPE_COLORS[t.type] || '#64748b';
              const pct = Math.max(8, (t.count / maxTypeCount) * 100);
              return (
                <div key={t.type} style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 4 }}>
                  <span style={{ fontSize: 11, color: '#64748b', width: 80, flexShrink: 0, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }} title={t.type}>
                    {t.type}
                  </span>
                  <div style={{ flex: 1, height: 6, background: '#f1f5f9', borderRadius: 3, overflow: 'hidden' }}>
                    <div style={{ width: `${pct}%`, height: '100%', background: color, borderRadius: 3, transition: 'width 0.3s' }} />
                  </div>
                  <span style={{ fontSize: 11, color: '#94a3b8', width: 36, textAlign: 'right', flexShrink: 0 }}>{formatNumber(t.count)}</span>
                </div>
              );
            })}
          </div>
        )}

        {project.layers && project.layers.length > 0 && (
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4, marginBottom: 12 }}>
            {project.layers.map((layer) => (
              <Tag
                key={layer}
                color={LAYER_COLORS[layer] || '#64748b'}
                style={{ fontSize: 10, margin: 0, borderRadius: 4, padding: '1px 8px', textTransform: 'uppercase', letterSpacing: 0.5 }}
              >
                {layer}
              </Tag>
            ))}
          </div>
        )}

        <div style={{ borderTop: '1px solid #f1f5f9', paddingTop: 10, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <Tooltip title={new Date(project.createdAt).toLocaleString()}>
            <span style={{ fontSize: 11, color: '#94a3b8', display: 'flex', alignItems: 'center', gap: 4 }}>
              <ClockCircleOutlined style={{ fontSize: 11 }} />
              {relativeTime(project.createdAt)}
            </span>
          </Tooltip>
          {project.nodeCount > 0 && (
            <span style={{ fontSize: 11, color: '#94a3b8' }}>
              {(project.edgeCount / project.nodeCount).toFixed(2)} edges/node
            </span>
          )}
        </div>
      </div>
    </Card>
  );
};

export default ProjectCard;
