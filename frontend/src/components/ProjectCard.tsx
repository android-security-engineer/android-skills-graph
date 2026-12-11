import React from 'react';
import { Card, Tooltip, Button } from 'antd';
import {
  DeleteOutlined,
  NodeIndexOutlined,
  ApartmentOutlined,
  ClockCircleOutlined,
} from '@ant-design/icons';
import type { Project } from '../types';

const GRADIENT_HEADER: React.CSSProperties = {
  height: 6,
  background: 'linear-gradient(135deg, #3b82f6 0%, #8b5cf6 50%, #06b6d4 100%)',
  borderRadius: '8px 8px 0 0',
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

        {(project.description || project.id) && (
          <div style={{ display: 'flex', alignItems: 'center', gap: 4, marginBottom: 14 }}>
            <span style={{ fontSize: 12, color: '#64748b', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }} title={project.description ?? project.id}>
              {project.description || project.id}
            </span>
          </div>
        )}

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
          {(project.nodeCount ?? 0) > 0 && (
            <span style={{ fontSize: 11, color: '#94a3b8' }}>
              Skill knowledge base · click to explore
            </span>
          )}
        </div>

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
