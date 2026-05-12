import { describe, test, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import ProjectCard from '../ProjectCard';
import type { Project } from '../../types';

vi.mock('@ant-design/icons', () => {
  const createIcon = (name: string) => {
    const Icon = () => null;
    Icon.displayName = name;
    return Icon;
  };
  return {
    DeleteOutlined: createIcon('DeleteOutlined'),
    FileZipOutlined: createIcon('FileZipOutlined'),
    NodeIndexOutlined: createIcon('NodeIndexOutlined'),
    ApartmentOutlined: createIcon('ApartmentOutlined'),
    AppstoreOutlined: createIcon('AppstoreOutlined'),
    ClockCircleOutlined: createIcon('ClockCircleOutlined'),
  };
});

const baseProject: Project = {
  id: 'p1',
  name: 'TestApp',
  apkName: 'test.apk',
  createdAt: new Date().toISOString(),
  nodeCount: 100,
  edgeCount: 200,
  nodesByType: [
    { type: 'SmaliClass', count: 50 },
    { type: 'SmaliMethod', count: 40 },
    { type: 'SmaliField', count: 10 },
  ],
  layers: ['dex', 'native'],
};

function renderCard(project: Project = baseProject) {
  return render(
    <ProjectCard
      project={project}
      onClick={vi.fn()}
      onDelete={vi.fn()}
    />,
  );
}

describe('ProjectCard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  test('renders project name', () => {
    renderCard();
    expect(screen.getByText('TestApp')).toBeInTheDocument();
  });

  test('renders APK name', () => {
    renderCard();
    expect(screen.getByText('test.apk')).toBeInTheDocument();
  });

  test('renders node count', () => {
    renderCard();
    expect(screen.getByText('100')).toBeInTheDocument();
  });

  test('renders edge count', () => {
    renderCard();
    expect(screen.getByText('200')).toBeInTheDocument();
  });

  test('renders layer tags', () => {
    renderCard();
    expect(screen.getByText('dex')).toBeInTheDocument();
    expect(screen.getByText('native')).toBeInTheDocument();
  });

  test('calls onClick when card is clicked', () => {
    const onClick = vi.fn();
    render(
      <ProjectCard project={baseProject} onClick={onClick} onDelete={vi.fn()} />,
    );
    // Card component itself is clickable
    const card = screen.getByText('TestApp').closest('.ant-card');
    expect(card).toBeTruthy();
    fireEvent.click(card!);
    expect(onClick).toHaveBeenCalledOnce();
  });

  test('calls onDelete when delete button clicked', () => {
    const onDelete = vi.fn();
    render(
      <ProjectCard project={baseProject} onClick={vi.fn()} onDelete={onDelete} />,
    );
    // The delete button — it's the only button in the card (type="text" danger)
    const deleteButtons = screen.getAllByRole('button');
    expect(deleteButtons.length).toBeGreaterThanOrEqual(1);
    // Click the last button (the delete icon button) — or any small text button
    const deleteBtn = deleteButtons.find((btn) => btn.classList.contains('ant-btn-sm'));
    expect(deleteBtn).toBeTruthy();
    fireEvent.click(deleteBtn!);
    expect(onDelete).toHaveBeenCalledOnce();
  });
});
