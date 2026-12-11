import { describe, test, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BrowserRouter } from 'react-router-dom';
import About from '../About';

// Mock ant-design icons
vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    CodeOutlined: createIcon('CodeOutlined'),
    DatabaseOutlined: createIcon('DatabaseOutlined'),
    ApiOutlined: createIcon('ApiOutlined'),
  };
});

function renderAbout() {
  return render(
    <BrowserRouter>
      <About />
    </BrowserRouter>,
  );
}

describe('About', () => {
  test('renders About Skills Graph title', () => {
    renderAbout();
    expect(screen.getByText('About Skills Graph')).toBeInTheDocument();
  });

  test('renders description paragraph', () => {
    renderAbout();
    expect(screen.getByText(/Skills Graph is an Android/)).toBeInTheDocument();
  });

  test('renders Tech Stack card', () => {
    renderAbout();
    expect(screen.getByText('Tech Stack')).toBeInTheDocument();
  });

  test('renders Modules card', () => {
    renderAbout();
    expect(screen.getByText('Modules')).toBeInTheDocument();
  });

  test('renders tech stack tags', () => {
    renderAbout();
    expect(screen.getByText('Java 21')).toBeInTheDocument();
    expect(screen.getByText('Spring Boot 3')).toBeInTheDocument();
    expect(screen.getByText('React 19')).toBeInTheDocument();
    expect(screen.getByText('Ant Design 6')).toBeInTheDocument();
    expect(screen.getByText('Neo4j 5')).toBeInTheDocument();
  });

  test('renders module descriptions', () => {
    renderAbout();
    expect(screen.getByText('graph-model')).toBeInTheDocument();
    expect(screen.getByText('skill-importer')).toBeInTheDocument();
    expect(screen.getByText('mcp-server')).toBeInTheDocument();
    expect(screen.getByText('graph-store')).toBeInTheDocument();
    expect(screen.getByText('web-server')).toBeInTheDocument();
  });
});
