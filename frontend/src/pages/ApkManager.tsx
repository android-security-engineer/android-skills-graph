import React, { useState, useEffect } from 'react';
import { Upload, Typography, Alert, Card, Descriptions, Button } from 'antd';
import { InboxOutlined, CheckCircleOutlined } from '@ant-design/icons';
import { useNavigate, useParams } from 'react-router-dom';
import { uploadApk } from '../services/api';

const { Title, Text } = Typography;
const { Dragger } = Upload;

const ApkManager: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();
  const [result, setResult] = useState<Record<string, unknown> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  const isNewProject = projectId === 'new';

  const handleUpload = async (file: File) => {
    setUploading(true);
    setError(null);
    try {
      const projectName = file.name.replace('.apk', '').replace('.dex', '');
      const data = await uploadApk(file, projectName);
      setResult(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Upload failed');
    } finally {
      setUploading(false);
    }
    return false;
  };

  useEffect(() => {
    if (result && typeof result.projectId === 'string') {
      const timer = setTimeout(() => {
        navigate(`/projects/${result.projectId}`);
      }, 3000);
      return () => clearTimeout(timer);
    }
  }, [result, navigate]);

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        {isNewProject ? 'Create New Project' : 'Upload APK'}
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Upload an APK or DEX file to analyze its code structure
      </Text>
      <Dragger
        accept=".apk,.dex"
        showUploadList={false}
        beforeUpload={(file) => { handleUpload(file); return false; }}
        disabled={uploading}
        style={{
          borderRadius: 4,
          border: '2px dashed #93c5fd',
          background: '#f0f9ff',
          padding: '40px 20px',
        }}
      >
        <p className="ant-upload-drag-icon">
          <InboxOutlined style={{ fontSize: 48, color: '#2563eb' }} />
        </p>
        <p className="ant-upload-text" style={{ color: '#1e293b', fontSize: 16 }}>
          Click or drag APK/DEX file to upload
        </p>
        <p className="ant-upload-hint" style={{ color: '#64748b' }}>
          {isNewProject
            ? 'A new project will be created automatically for this APK'
            : 'File will be imported into the current project'}
        </p>
      </Dragger>

      {error && <Alert type="error" message={error} style={{ marginTop: 16 }} />}
      {result && (
        <Card
          title={<span><CheckCircleOutlined style={{ color: '#52c41a', marginRight: 8 }} />Upload Successful</span>}
          style={{ marginTop: 16, borderRadius: 4, border: '1px solid #e2e8f0' }}
        >
          <Descriptions column={2}>
            <Descriptions.Item label="Filename">{String(result.filename)}</Descriptions.Item>
            <Descriptions.Item label="Project ID">{String(result.projectId ?? 'N/A')}</Descriptions.Item>
            <Descriptions.Item label="Total Nodes">{String(result.totalNodes)}</Descriptions.Item>
            <Descriptions.Item label="Total Edges">{String(result.totalEdges)}</Descriptions.Item>
            <Descriptions.Item label="Native Methods">{String(result.nativeMethods)}</Descriptions.Item>
          </Descriptions>
          {typeof result.projectId === 'string' && (
            <>
              <Button
                type="primary"
                style={{ marginTop: 12 }}
                onClick={() => navigate(`/projects/${result.projectId}`)}
              >
                Go to Project Dashboard
              </Button>
              <div style={{ marginTop: 8 }}>
                <Text type="secondary" style={{ fontSize: 12 }}>
                  Redirecting to dashboard in 3 seconds...
                </Text>
              </div>
            </>
          )}
        </Card>
      )}
    </div>
  );
};

export default ApkManager;
