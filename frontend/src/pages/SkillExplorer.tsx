import React, { useState, useCallback } from 'react';
import {
  Typography,
  Card,
  Row,
  Col,
  Input,
  Button,
  Tag,
  Spin,
  Empty,
  Descriptions,
  Space,
  Divider,
  Select,
  Alert,
  Tabs,
} from 'antd';
import {
  SearchOutlined,
  ApartmentOutlined,
  WarningOutlined,
  LinkOutlined,
  SwapOutlined,
} from '@ant-design/icons';
import { useParams, useNavigate } from 'react-router-dom';
import {
  searchNodes,
  getNeighbors,
  findSkillDependencies,
  findSkillConflicts,
  findSkillComplements,
  findSkillImpact,
  findSkillSubstitutes,
} from '../services/api';
import type {
  GraphNode,
  SkillDependenciesResult,
  SkillConflictsResult,
  SkillComplementsResult,
  SkillImpactResult,
  SkillSubstitutesResult,
} from '../types';

const { Title, Text, Link } = Typography;

const relationColors: Record<string, string> = {
  DEPENDS_ON: 'blue',
  CONFLICTS_WITH: 'red',
  COMPLEMENTS: 'green',
  EXTENDS: 'purple',
  USES_TOOL: 'orange',
  BELONGS_TO: 'cyan',
  IMPLEMENTS: 'geekblue',
  REQUIRES_PARAM: 'default',
};

const SkillExplorer: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const navigate = useNavigate();

  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<GraphNode[]>([]);
  const [selectedSkill, setSelectedSkill] = useState<GraphNode | null>(null);
  const [loading, setLoading] = useState(false);

  const [dependencies, setDependencies] = useState<SkillDependenciesResult | null>(null);
  const [conflicts, setConflicts] = useState<SkillConflictsResult | null>(null);
  const [complements, setComplements] = useState<SkillComplementsResult | null>(null);
  const [impact, setImpact] = useState<SkillImpactResult | null>(null);
  const [substitutes, setSubstitutes] = useState<SkillSubstitutesResult | null>(null);
  const [analysisLoading, setAnalysisLoading] = useState(false);

  const goToGraph = useCallback(
    (nodeId: string) => {
      navigate(`/projects/${projectId}/graph?node=${nodeId}`);
    },
    [navigate, projectId],
  );

  const handleSearch = useCallback(async () => {
    if (!searchQuery.trim()) return;
    setLoading(true);
    try {
      const results = await searchNodes(searchQuery, 20, projectId);
      setSearchResults(results.filter((n) => n.type === 'Skill'));
    } catch {
      setSearchResults([]);
    } finally {
      setLoading(false);
    }
  }, [searchQuery, projectId]);

  const handleSelectSkill = useCallback(
    async (skillId: string) => {
      const skill = searchResults.find((n) => n.id === skillId);
      if (!skill) return;
      setSelectedSkill(skill);
      setAnalysisLoading(true);
      try {
        const [depResult, conflictResult, complementResult, impactResult, subResult] = await Promise.allSettled([
          findSkillDependencies(skill.id, 3, projectId),
          findSkillConflicts(skill.id, projectId),
          findSkillComplements(skill.id, projectId),
          findSkillImpact(skill.id, projectId, 3),
          findSkillSubstitutes(skill.id, projectId),
        ]);
        setDependencies(depResult.status === 'fulfilled' ? depResult.value : null);
        setConflicts(conflictResult.status === 'fulfilled' ? conflictResult.value : null);
        setComplements(complementResult.status === 'fulfilled' ? complementResult.value : null);
        setImpact(impactResult.status === 'fulfilled' ? impactResult.value : null);
        setSubstitutes(subResult.status === 'fulfilled' ? subResult.value : null);
      } catch {
        // all results remain null
      } finally {
        setAnalysisLoading(false);
      }
    },
    [searchResults, projectId],
  );

  const severityColors: Record<string, string> = {
    low: 'green', medium: 'orange', high: 'red',
  };

  return (
    <div>
      <Title level={3} style={{ margin: 0, marginBottom: 20, color: '#1e293b' }}>
        <ApartmentOutlined /> Skill Explorer
      </Title>
      <Text type="secondary" style={{ display: 'block', marginBottom: 16, fontSize: 13, marginTop: -12 }}>
        Explore skill relationships: dependencies, conflicts, complements, and impact analysis
      </Text>

      <Card style={{ marginBottom: 16 }}>
        <Space.Compact style={{ width: '100%' }}>
          <Input
            size="large"
            placeholder="Search for a skill..."
            prefix={<SearchOutlined />}
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onPressEnter={handleSearch}
          />
          <Button size="large" type="primary" onClick={handleSearch} loading={loading}>
            Search
          </Button>
        </Space.Compact>

        {searchResults.length > 0 && (
          <div style={{ marginTop: 12 }}>
            <Select
              showSearch
              style={{ width: '100%' }}
              placeholder="Select a skill to explore"
              optionFilterProp="label"
              onChange={handleSelectSkill}
              options={searchResults.map((n) => ({
                value: n.id,
                label: (
                  <Space>
                    <Tag color="green">Skill</Tag>
                    <span>{n.displayName || n.name}</span>
                  </Space>
                ),
              }))}
            />
          </div>
        )}
      </Card>

      {selectedSkill && (
        <Card
          title={
            <Space>
              <ApartmentOutlined />
              <span>{selectedSkill.displayName || selectedSkill.name}</span>
              <Tag color="green">Skill</Tag>
              <Link onClick={() => goToGraph(selectedSkill.id)}>View in Graph</Link>
            </Space>
          }
        >
          {analysisLoading ? (
            <div style={{ textAlign: 'center', padding: 24 }}>
              <Spin tip="Analyzing skill relationships..." />
            </div>
          ) : (
            <Tabs
              items={[
                {
                  key: 'dependencies',
                  label: <Space><LinkOutlined />Dependencies</Space>,
                  children: dependencies ? (
                    <div>
                      <Descriptions column={2} size="small" style={{ marginBottom: 12 }}>
                        <Descriptions.Item label="Total Dependencies">{dependencies.totalDependencies}</Descriptions.Item>
                        <Descriptions.Item label="Max Depth">{dependencies.maxDepth}</Descriptions.Item>
                      </Descriptions>
                      {dependencies.dependencies.length > 0 ? (
                        dependencies.dependencies.map((dep, i) => (
                          <Card key={i} size="small" style={{ marginBottom: 4 }}>
                            <Space>
                              <Link onClick={() => goToGraph(dep.skillId)}>{dep.skillName}</Link>
                              <Tag color={relationColors[dep.dependencyType] ?? 'default'}>{dep.dependencyType}</Tag>
                              <Tag>depth: {dep.depth}</Tag>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No dependencies found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No dependency data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'conflicts',
                  label: <Space><WarningOutlined />Conflicts</Space>,
                  children: conflicts ? (
                    <div>
                      {conflicts.totalConflicts > 0 && (
                        <Alert
                          type={conflicts.highSeverityCount > 0 ? 'error' : 'warning'}
                          message={`${conflicts.totalConflicts} conflict(s) found (${conflicts.highSeverityCount} high severity)`}
                          showIcon
                          style={{ marginBottom: 12 }}
                        />
                      )}
                      {conflicts.conflicts.length > 0 ? (
                        conflicts.conflicts.map((c, i) => (
                          <Card key={i} size="small" style={{ marginBottom: 4 }}>
                            <Space direction="vertical" size={4}>
                              <Space>
                                <Tag color={severityColors[c.severity] ?? 'default'}>{c.severity}</Tag>
                                <Text>{c.skillA} &lt;-&gt; {c.skillB}</Text>
                              </Space>
                              <Text type="secondary" style={{ fontSize: 12 }}>{c.description}</Text>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No conflicts detected" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No conflict data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'complements',
                  label: <Space><SwapOutlined />Complements</Space>,
                  children: complements ? (
                    <div>
                      <Descriptions column={1} size="small" style={{ marginBottom: 12 }}>
                        <Descriptions.Item label="Total Complements">{complements.totalComplements}</Descriptions.Item>
                      </Descriptions>
                      {complements.complements.length > 0 ? (
                        complements.complements.map((c, i) => (
                          <Card key={i} size="small" style={{ marginBottom: 4 }}>
                            <Space direction="vertical" size={4}>
                              <Space>
                                <Link onClick={() => goToGraph(c.skillId)}>{c.skillName}</Link>
                                <Tag color="green">synergy: {(c.synergyScore * 100).toFixed(0)}%</Tag>
                              </Space>
                              <Text type="secondary" style={{ fontSize: 12 }}>{c.description}</Text>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No complements found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No complement data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'impact',
                  label: <Space><ApartmentOutlined />Impact</Space>,
                  children: impact ? (
                    <div>
                      <Descriptions column={3} size="small" style={{ marginBottom: 12 }}>
                        <Descriptions.Item label="Directly Affected">{impact.directlyAffected}</Descriptions.Item>
                        <Descriptions.Item label="Indirectly Affected">{impact.indirectlyAffected}</Descriptions.Item>
                        <Descriptions.Item label="Total Affected">{impact.totalAffected}</Descriptions.Item>
                      </Descriptions>
                      {impact.affectedSkills.length > 0 ? (
                        impact.affectedSkills.map((s, i) => (
                          <Card key={i} size="small" style={{ marginBottom: 4 }}>
                            <Space>
                              <Link onClick={() => goToGraph(s.id)}>{s.name}</Link>
                              <Tag color={relationColors[s.relationType] ?? 'default'}>{s.relationType}</Tag>
                              <Tag>distance: {s.distance}</Tag>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No affected skills" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No impact data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
                {
                  key: 'substitutes',
                  label: 'Substitutes',
                  children: substitutes ? (
                    <div>
                      {substitutes.substitutes.length > 0 ? (
                        substitutes.substitutes.map((s, i) => (
                          <Card key={i} size="small" style={{ marginBottom: 4 }}>
                            <Space direction="vertical" size={4}>
                              <Space>
                                <Link onClick={() => goToGraph(s.skillId)}>{s.skillName}</Link>
                                <Tag color="blue">similarity: {(s.similarity * 100).toFixed(0)}%</Tag>
                              </Space>
                              <div>
                                {s.sharedTools.length > 0 && (
                                  <span>Shared tools: {s.sharedTools.join(', ')} </span>
                                )}
                                {s.sharedConcepts.length > 0 && (
                                  <span>Shared concepts: {s.sharedConcepts.join(', ')}</span>
                                )}
                              </div>
                            </Space>
                          </Card>
                        ))
                      ) : (
                        <Empty description="No substitutes found" image={Empty.PRESENTED_IMAGE_SIMPLE} />
                      )}
                    </div>
                  ) : <Empty description="No substitute data" image={Empty.PRESENTED_IMAGE_SIMPLE} />,
                },
              ]}
            />
          )}
        </Card>
      )}

      {!selectedSkill && !loading && searchResults.length === 0 && (
        <Card>
          <Empty description="Search for a skill to explore its relationships" image={Empty.PRESENTED_IMAGE_SIMPLE} />
        </Card>
      )}
    </div>
  );
};

export default SkillExplorer;
