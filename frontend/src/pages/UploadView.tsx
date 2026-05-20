import React from 'react';
import { Typography, Card, Empty, Upload, Button } from 'antd';
import { UploadOutlined } from '@ant-design/icons';
import { useParams } from 'react-router-dom';

const { Title } = Typography;

const UploadView: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();

  return (
    <div>
      <Title level={3}><UploadOutlined /> Upload APK</Title>
      <Card>
        <Upload action={`/api/v1/import/${projectId}`} accept=".apk,.dex,.jar" showUploadList>
          <Button icon={<UploadOutlined />}>Select APK file</Button>
        </Upload>
        <Empty description="Upload an APK to analyze" style={{ marginTop: 16 }} />
      </Card>
    </div>
  );
};

export default UploadView;