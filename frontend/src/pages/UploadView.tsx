import React, { useState } from 'react';
import { Typography, Card, Upload, Button, Alert, Spin, Progress, Space, Tag } from 'antd';
import { UploadOutlined, CheckCircleOutlined, FileTextOutlined } from '@ant-design/icons';
import type { UploadProps } from 'antd';
import { useParams, useNavigate } from 'react-router-dom';
import { importSkills, getImportStatus } from '../services/api';

const { Title, Text } = Typography;

interface JobState {
  jobId: string;
  status: string;
  fileName: string;
  progress: number;
}

const UploadView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [job, setJob] = useState<JobState | null>(null);

  const pollStatus = async (jobId: string, fileName: string) => {
    // Poll import status until it leaves a pending state.
    for (let i = 0; i < 60; i++) {
      await new Promise((r) => setTimeout(r, 2000));
      try {
        const s = await getImportStatus(jobId);
        const status = String(s.status ?? 'UNKNOWN');
        setJob({ jobId, status, fileName, progress: Math.min(95, 20 + i * 3) });
        if (!['PENDING', 'RUNNING', 'QUEUED'].includes(status.toUpperCase())) {
          setJob({ jobId, status, fileName, progress: 100 });
          return;
        }
      } catch {
        // keep polling on transient errors
      }
    }
  };

  const uploadProps: UploadProps = {
    accept: '.json,.yaml,.yml',
    showUploadList: false,
    beforeUpload: async (file) => {
      if (!projectId) {
        setError('No project selected');
        return false;
      }
      setUploading(true);
      setError(null);
      setJob(null);
      try {
        const result = await importSkills(file as File, projectId);
        setJob({ jobId: result.jobId, status: 'QUEUED', fileName: file.name, progress: 10 });
        await pollStatus(result.jobId, file.name);
      } catch (e) {
        setError(e instanceof Error ? e.message : 'Import failed');
      } finally {
        setUploading(false);
      }
      return false;
    },
  };

  const done = job && !['PENDING', 'RUNNING', 'QUEUED'].includes(job.status.toUpperCase());
  const failed = job && ['FAILED', 'ERROR'].includes(job.status.toUpperCase());

  return (
    <div>
      <Title level={3}><UploadOutlined /> Import Skills</Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Import a skill definition file (JSON / YAML) into this knowledge base. Relations are validated
        and wired as typed directed edges.
      </Text>
      <Card>
        <Upload.Dragger {...uploadProps} disabled={uploading}>
          <p className="ant-upload-drag-icon">
            {uploading ? <Spin /> : <FileTextOutlined style={{ color: '#2563eb' }} />}
          </p>
          <p className="ant-upload-text">
            {uploading ? 'Uploading & importing...' : 'Click or drag a skill file here'}
          </p>
          <p className="ant-upload-hint">Supports .json, .yaml, .yml skill definitions</p>
        </Upload.Dragger>

        {error && (
          <Alert type="error" message={error} showIcon style={{ marginTop: 16 }} />
        )}

        {job && (
          <Card size="small" style={{ marginTop: 16 }}>
            <Space direction="vertical" style={{ width: '100%' }} size={8}>
              <Space>
                <Text strong style={{ fontSize: 13 }}>{job.fileName}</Text>
                <Tag color={failed ? 'red' : done ? 'green' : 'processing'}>{job.status}</Tag>
              </Space>
              {!done && <Progress percent={job.progress} size="small" showInfo={false} />}
              {done && !failed && (
                <Alert
                  type="success"
                  showIcon
                  message={<span><CheckCircleOutlined /> Import finished</span>}
                  action={
                    <Space>
                      <Button size="small" onClick={() => navigate(`/projects/${projectId}/skills/map`)}>
                        View Skill Map
                      </Button>
                      <Button size="small" onClick={() => navigate(`/projects/${projectId}/skills/coverage`)}>
                        View Coverage
                      </Button>
                    </Space>
                  }
                />
              )}
              {failed && (
                <Alert type="error" showIcon message="Import failed — check the file format and try again" />
              )}
            </Space>
          </Card>
        )}

        {!job && !error && (
          <div style={{ marginTop: 16 }}>
            <Text type="secondary" style={{ fontSize: 12 }}>
              Tip: a skill file declares skills, categories, tools, concepts, and typed relations
              (DEPENDS_ON, COMPLEMENTS, CONFLICTS_WITH, ...). Invalid relation targets are rejected
              with a clear error.
            </Text>
            <div style={{ marginTop: 8 }}>
              <Button icon={<UploadOutlined />} onClick={() => navigate('/projects')}>
                Back to Projects
              </Button>
            </div>
          </div>
        )}
      </Card>
    </div>
  );
};

export default UploadView;
