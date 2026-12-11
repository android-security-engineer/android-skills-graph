import React from 'react';
import { Layout, Menu } from 'antd';
import { Outlet, useNavigate, useLocation } from 'react-router-dom';
import {
  HomeOutlined,
  FolderOutlined,
  InfoCircleOutlined,
} from '@ant-design/icons';

const { Header, Content } = Layout;

const navItems = [
  { key: '/', icon: <HomeOutlined />, label: 'Home' },
  { key: '/projects', icon: <FolderOutlined />, label: 'Projects' },
  { key: '/about', icon: <InfoCircleOutlined />, label: 'About' },
];

const RootLayout: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();

  const activeKey = location.pathname === '/' ? '/' :
    navItems.find((item) => item.key !== '/' && location.pathname.startsWith(item.key))?.key ?? '/';

  return (
    <Layout style={{ minHeight: '100vh', background: '#f8fafc' }}>
      <Header style={{
        background: '#ffffff',
        borderBottom: '1px solid #e2e8f0',
        display: 'flex',
        alignItems: 'center',
        padding: '0 24px',
        height: 56,
        lineHeight: '56px',
        gap: 32,
      }}>
        <span
          onClick={() => navigate('/')}
          style={{
            fontSize: 18,
            fontWeight: 700,
            color: '#1e293b',
            cursor: 'pointer',
            whiteSpace: 'nowrap',
          }}
        >
          Skills Graph
        </span>
        <Menu
          mode="horizontal"
          selectedKeys={[activeKey]}
          items={navItems}
          onClick={({ key }) => navigate(key)}
          style={{
            border: 'none',
            flex: 1,
            background: 'transparent',
            lineHeight: '54px',
          }}
        />
      </Header>
      <Content style={{ padding: 24, maxWidth: 1400, margin: '0 auto', width: '100%' }}>
        <Outlet />
      </Content>
    </Layout>
  );
};

export default RootLayout;
