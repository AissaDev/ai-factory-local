import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AlertTriangle, CheckCircle2, Database, Download, FileText, RefreshCw, Search, Shield, Upload } from 'lucide-react';
import { apiFetch } from '../api/client.js';

const SUPPORTED_REDACTION_FORMATS = new Set(['csv', 'json', 'jsonl', 'txt', 'md']);
const TERMINAL_ANALYSIS_STATES = new Set(['SUCCEEDED', 'FAILED', 'TIMED_OUT']);
const TERMINAL_PREPARATION_STATES = new Set([
  'READY_FOR_REVIEW', 'APPROVED', 'REJECTED', 'FAILED', 'TIMED_OUT',
]);
const CLASSIFICATION_LEVELS = {
  PUBLIC: 0,
  INTERNAL: 1,
  CONFIDENTIAL: 2,
  RESTRICTED: 3,
};

async function readErrorMessage(response) {
  const payload = await response.json().catch(() => null);
  return payload?.message || payload?.error || `Requête refusée (HTTP ${response.status})`;
}

function parseJson(value) {
  if (!value) return null;
  try {
    return JSON.parse(value);
  } catch {
    return null;
  }
}

function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes < 0) return '—';
  if (bytes < 1024) return `${bytes} o`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} Ko`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} Mo`;
}

function StatusPill({ status }) {
  const colors = {
    QUEUED: 'bg-slate-700 text-slate-200',
    RUNNING: 'bg-blue-500/10 text-blue-300',
    SUCCEEDED: 'bg-emerald-500/10 text-emerald-300',
    READY_FOR_REVIEW: 'bg-amber-500/10 text-amber-300',
    APPROVED: 'bg-emerald-500/10 text-emerald-300',
    REJECTED: 'bg-rose-500/10 text-rose-300',
    FAILED: 'bg-rose-500/10 text-rose-300',
    TIMED_OUT: 'bg-rose-500/10 text-rose-300',
    PENDING: 'bg-amber-500/10 text-amber-300',
    NOT_REQUIRED: 'bg-slate-700 text-slate-200',
  };
  return (
    <span className={`inline-flex rounded-full px-2.5 py-1 text-xs font-medium ${colors[status] || 'bg-slate-700 text-slate-200'}`}>
      {status || 'INCONNU'}
    </span>
  );
}

export default function DatasetStudio({
  projects,
  selectedProjectId,
  onSelectProject,
  accessToken,
}) {
  const datasetsRequestRef = useRef(0);
  const versionsRequestRef = useRef(0);
  const ragIndexesRequestRef = useRef(0);
  const [datasets, setDatasets] = useState([]);
  const [datasetsLoading, setDatasetsLoading] = useState(false);
  const [datasetsError, setDatasetsError] = useState('');
  const [selectedDatasetId, setSelectedDatasetId] = useState('');
  const [selectedVersionNumber, setSelectedVersionNumber] = useState(null);
  const [versions, setVersions] = useState([]);
  const [versionsLoading, setVersionsLoading] = useState(false);
  const [uploadName, setUploadName] = useState('');
  const [uploadDescription, setUploadDescription] = useState('');
  const [classification, setClassification] = useState('INTERNAL');
  const [uploadFile, setUploadFile] = useState(null);
  const [uploading, setUploading] = useState(false);
  const [versionFile, setVersionFile] = useState(null);
  const [uploadingVersion, setUploadingVersion] = useState(false);
  const [versionUploadError, setVersionUploadError] = useState('');
  const [versionUploadSuccess, setVersionUploadSuccess] = useState('');
  const [uploadError, setUploadError] = useState('');
  const [uploadSuccess, setUploadSuccess] = useState('');
  const [analysis, setAnalysis] = useState(null);
  const [analysisError, setAnalysisError] = useState('');
  const [preparation, setPreparation] = useState(null);
  const [preparationError, setPreparationError] = useState('');
  const [reviewBusy, setReviewBusy] = useState(false);
  const [reviewComment, setReviewComment] = useState('');
  const [downloadError, setDownloadError] = useState('');
  const [ragIndexes, setRagIndexes] = useState([]);
  const [ragIndexesLoading, setRagIndexesLoading] = useState(false);
  const [ragIndexSubmitting, setRagIndexSubmitting] = useState(false);
  const [ragIndexError, setRagIndexError] = useState('');
  const [ragQuery, setRagQuery] = useState('');
  const [ragSearchLoading, setRagSearchLoading] = useState(false);
  const [ragSearchError, setRagSearchError] = useState('');
  const [ragSearchResults, setRagSearchResults] = useState(null);
  const [ragAnswer, setRagAnswer] = useState(null);
  const [ragAnswerLoading, setRagAnswerLoading] = useState(false);
  const [ragAnswerError, setRagAnswerError] = useState('');

  const selectedProject = projects.find((project) => project.id === selectedProjectId) || null;
  const projectClassification = selectedProject?.defaultDataClassification || 'INTERNAL';
  const projectClassificationLevel = CLASSIFICATION_LEVELS[projectClassification] ?? 1;
  const selectedDataset = useMemo(
    () => datasets.find((dataset) => dataset.id === selectedDatasetId) || null,
    [datasets, selectedDatasetId],
  );
  const latestVersion = selectedDataset?.latestVersion || null;
  const selectedVersion = versions.find(
    (version) => version.datasetId === selectedDatasetId
      && version.versionNumber === selectedVersionNumber,
  ) || latestVersion;
  const selectedExtension = selectedVersion?.originalFileName?.split('.').pop()?.toLowerCase() || '';
  const canRedact = Boolean(
    selectedVersion
      && SUPPORTED_REDACTION_FORMATS.has(selectedExtension)
      && (selectedVersion.kind !== 'PREPARED' || selectedVersion.reviewStatus === 'APPROVED'),
  );
  const preparationAwaitingDecision = preparation?.status === 'READY_FOR_REVIEW';
  const redactionSummary = parseJson(preparation?.summaryJson);
  const selectedVersionCanBeIndexed = Boolean(
    selectedVersion
      && (selectedVersion.kind !== 'PREPARED' || selectedVersion.reviewStatus === 'APPROVED'),
  );
  const hasPendingRagIndex = ragIndexes.some((index) => ['QUEUED', 'RUNNING'].includes(index.status));

  const loadDatasets = useCallback(async () => {
    const requestId = ++datasetsRequestRef.current;
    if (!selectedProjectId) {
      setDatasets([]);
      setSelectedDatasetId('');
      setVersions([]);
      return;
    }
    setDatasetsLoading(true);
    setDatasetsError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets`,
        { headers: { Accept: 'application/json' } },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const result = await response.json();
      if (requestId !== datasetsRequestRef.current) return;
      const list = Array.isArray(result) ? result : [];
      setDatasets(list);
      setSelectedDatasetId((current) =>
        list.some((dataset) => dataset.id === current) ? current : (list[0]?.id || ''),
      );
    } catch (error) {
      if (requestId === datasetsRequestRef.current) {
        setDatasetsError(error.message || 'Impossible de charger les datasets.');
      }
    } finally {
      if (requestId === datasetsRequestRef.current) setDatasetsLoading(false);
    }
  }, [accessToken, selectedProjectId]);

  const loadVersions = useCallback(async () => {
    const requestId = ++versionsRequestRef.current;
    const datasetBelongsToProject = datasets.some(
      (dataset) => dataset.id === selectedDatasetId && dataset.projectId === selectedProjectId,
    );
    if (!selectedProjectId || !selectedDatasetId || !datasetBelongsToProject) {
      setVersions([]);
      setSelectedVersionNumber(null);
      setVersionsLoading(false);
      return;
    }
    setVersionsLoading(true);
    setDatasetsError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions`,
        { headers: { Accept: 'application/json' } },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const result = await response.json();
      if (requestId !== versionsRequestRef.current) return;
      const list = Array.isArray(result) ? result : [];
      setVersions(list);
      setSelectedVersionNumber(list[0]?.versionNumber ?? null);
    } catch (error) {
      if (requestId === versionsRequestRef.current) {
        setDatasetsError(error.message || 'Impossible de charger les versions du dataset.');
      }
    } finally {
      if (requestId === versionsRequestRef.current) setVersionsLoading(false);
    }
  }, [accessToken, datasets, selectedDatasetId, selectedProjectId]);

  useEffect(() => {
    setAnalysis(null);
    setAnalysisError('');
    setPreparation(null);
    setPreparationError('');
    setVersions([]);
    setSelectedVersionNumber(null);
    setReviewComment('');
    setClassification(projectClassification);
    loadDatasets();
  }, [loadDatasets, projectClassification]);

  useEffect(() => {
    setAnalysis(null);
    setAnalysisError('');
    setPreparation(null);
    setPreparationError('');
    setReviewComment('');
  }, [selectedDatasetId]);

  useEffect(() => {
    if (selectedDatasetId) {
      loadVersions();
    } else {
      setVersions([]);
      setSelectedVersionNumber(null);
    }
  }, [loadVersions, selectedDatasetId]);

  const loadRagIndexes = useCallback(async () => {
    const requestId = ++ragIndexesRequestRef.current;
    if (!selectedProjectId || !selectedDatasetId || selectedVersionNumber == null) {
      setRagIndexes([]);
      setRagIndexesLoading(false);
      return;
    }
    setRagIndexesLoading(true);
    setRagIndexError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions/${selectedVersionNumber}/rag-indexes`,
        { headers: { Accept: 'application/json' } },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const result = await response.json();
      if (requestId === ragIndexesRequestRef.current) {
        setRagIndexes(Array.isArray(result) ? result : []);
      }
    } catch (error) {
      if (requestId === ragIndexesRequestRef.current) {
        setRagIndexError(error.message || "Impossible de charger l'état de l'index RAG.");
      }
    } finally {
      if (requestId === ragIndexesRequestRef.current) setRagIndexesLoading(false);
    }
  }, [accessToken, selectedDatasetId, selectedProjectId, selectedVersionNumber]);

  useEffect(() => {
    setRagIndexes([]);
    setRagIndexError('');
    setRagQuery('');
    setRagSearchResults(null);
    setRagSearchError('');
    setRagAnswer(null);
    setRagAnswerError('');
    loadRagIndexes();
  }, [loadRagIndexes]);

  useEffect(() => {
    if (!hasPendingRagIndex) return undefined;
    const interval = window.setInterval(loadRagIndexes, 1800);
    return () => window.clearInterval(interval);
  }, [hasPendingRagIndex, loadRagIndexes]);

  const handleRequestRagIndex = async () => {
    if (!selectedProjectId || !selectedDatasetId || !selectedVersion || !selectedVersionCanBeIndexed || ragIndexSubmitting) return;
    setRagIndexSubmitting(true);
    setRagIndexError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions/${selectedVersion.versionNumber}/rag-indexes`,
        { method: 'POST' },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const created = await response.json();
      setRagIndexes((current) => [created, ...current.filter((index) => index.id !== created.id)]);
      await loadRagIndexes();
    } catch (error) {
      setRagIndexError(error.message || "La demande d'indexation RAG a échoué.");
    } finally {
      setRagIndexSubmitting(false);
    }
  };

  const handleRagSearch = async (event) => {
    event.preventDefault();
    if (!selectedProjectId || !ragQuery.trim() || ragSearchLoading) return;
    setRagSearchLoading(true);
    setRagSearchError('');
    setRagSearchResults(null);
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/rag-search`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify({ query: ragQuery.trim(), limit: 5 }),
        },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      setRagSearchResults(await response.json());
    } catch (error) {
      setRagSearchError(error.message || 'La recherche sémantique a échoué.');
    } finally {
      setRagSearchLoading(false);
    }
  };

  const handleRagAnswer = async () => {
    if (!selectedProjectId || !ragQuery.trim() || ragAnswerLoading) return;
    setRagAnswerLoading(true);
    setRagAnswerError('');
    setRagAnswer(null);
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/rag-answer`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify({ query: ragQuery.trim(), limit: 6 }),
        },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      setRagAnswer(await response.json());
    } catch (error) {
      setRagAnswerError(error.message || 'La génération de la réponse sourcée a échoué.');
    } finally {
      setRagAnswerLoading(false);
    }
  };

  const pollAnalysis = useCallback(async () => {
    if (!analysis?.id || !selectedProjectId) return;
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/dataset-analyses/${analysis.id}`,
        { headers: { Accept: 'application/json' } },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const result = await response.json();
      setAnalysis(result);
      if (TERMINAL_ANALYSIS_STATES.has(result.status)) {
        if (result.status !== 'SUCCEEDED') {
          setAnalysisError(result.errorMessage || 'Le profilage a échoué.');
        }
      }
    } catch (error) {
      setAnalysisError(error.message || 'Impossible de suivre le profilage.');
    }
  }, [accessToken, analysis?.id, selectedProjectId]);

  useEffect(() => {
    if (!analysis?.id || TERMINAL_ANALYSIS_STATES.has(analysis.status)) return undefined;
    const interval = window.setInterval(pollAnalysis, 1800);
    return () => window.clearInterval(interval);
  }, [analysis?.id, analysis?.status, pollAnalysis]);

  const pollPreparation = useCallback(async () => {
    if (!preparation?.id || !selectedProjectId) return;
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/dataset-preparations/${preparation.id}`,
        { headers: { Accept: 'application/json' } },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const result = await response.json();
      setPreparation(result);
      if (TERMINAL_PREPARATION_STATES.has(result.status)) {
        if (result.status === 'FAILED' || result.status === 'TIMED_OUT') {
          setPreparationError(result.errorMessage || 'La préparation a échoué.');
        }
        if (result.status === 'READY_FOR_REVIEW') {
          loadDatasets();
          loadVersions();
        }
      }
    } catch (error) {
      setPreparationError(error.message || 'Impossible de suivre la préparation.');
    }
  }, [accessToken, loadDatasets, loadVersions, preparation?.id, selectedProjectId]);

  useEffect(() => {
    if (!preparation?.id || TERMINAL_PREPARATION_STATES.has(preparation.status)) return undefined;
    const interval = window.setInterval(pollPreparation, 1800);
    return () => window.clearInterval(interval);
  }, [pollPreparation, preparation?.id, preparation?.status]);

  const handleUpload = async (event) => {
    event.preventDefault();
    if (!selectedProjectId || !uploadName.trim() || !uploadFile || uploading) return;
    if (uploadFile.size > 50 * 1024 * 1024) {
      setUploadError('La taille maximale autorisée est de 50 Mo.');
      return;
    }
    setUploading(true);
    setUploadError('');
    setUploadSuccess('');
    const formData = new FormData();
    formData.set('name', uploadName.trim());
    formData.set('description', uploadDescription.trim());
    formData.set('dataClassification', classification);
    formData.set('file', uploadFile);

    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets`,
        { method: 'POST', body: formData },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const created = await response.json();
      setUploadName('');
      setUploadDescription('');
      setUploadFile(null);
      setUploadSuccess(`Dataset « ${created.name} » importé.`);
      setSelectedDatasetId(created.id);
      await loadDatasets();
      await loadVersions();
    } catch (error) {
      setUploadError(error.message || 'L’import du dataset a échoué.');
    } finally {
      setUploading(false);
    }
  };

  const handleUploadNewVersion = async (event) => {
    event.preventDefault();
    if (!selectedProjectId || !selectedDatasetId || !versionFile || uploadingVersion) return;
    if (versionFile.size > 50 * 1024 * 1024) {
      setVersionUploadError('La taille maximale autorisée est de 50 Mo.');
      return;
    }

    setUploadingVersion(true);
    setVersionUploadError('');
    setVersionUploadSuccess('');
    const formData = new FormData();
    formData.set('file', versionFile);

    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions`,
        { method: 'POST', body: formData },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const createdVersion = await response.json();
      setVersionFile(null);
      setVersionUploadSuccess(`Version v${createdVersion.versionNumber} importée sans écraser les versions précédentes.`);
      await loadDatasets();
      await loadVersions();
    } catch (error) {
      setVersionUploadError(error.message || 'L’ajout de version a échoué.');
    } finally {
      setUploadingVersion(false);
    }
  };

  const handleProfile = async () => {
    if (!selectedProjectId || !selectedDatasetId || !selectedVersion) return;
    setAnalysis(null);
    setAnalysisError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions/${selectedVersion.versionNumber}/profile`,
        { method: 'POST' },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      setAnalysis(await response.json());
    } catch (error) {
      setAnalysisError(error.message || 'La demande de profilage a échoué.');
    }
  };

  const handleRedact = async () => {
    if (!selectedProjectId || !selectedDatasetId || !selectedVersion || !canRedact) return;
    setPreparation(null);
    setPreparationError('');
    setReviewComment('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions/${selectedVersion.versionNumber}/redactions`,
        { method: 'POST' },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      setPreparation(await response.json());
    } catch (error) {
      setPreparationError(error.message || 'La redaction ciblée a échoué.');
    }
  };

  const handleReview = async (decision) => {
    if (!selectedProjectId || !preparation?.id || reviewBusy) return;
    setReviewBusy(true);
    setPreparationError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/dataset-preparations/${preparation.id}/${decision}`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ comment: reviewComment.trim() || null }),
        },
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      setPreparation(await response.json());
      await loadDatasets();
      await loadVersions();
    } catch (error) {
      setPreparationError(error.message || 'La décision de revue a échoué.');
    } finally {
      setReviewBusy(false);
    }
  };

  const handleDownload = async (version) => {
    if (!selectedProjectId || !selectedDatasetId || !version) return;
    setDownloadError('');
    try {
      const response = await apiFetch(
        `/api/projects/${selectedProjectId}/datasets/${selectedDatasetId}/versions/${version.versionNumber}/content`,
        {},
        accessToken,
      );
      if (!response.ok) throw new Error(await readErrorMessage(response));
      const blob = await response.blob();
      const objectUrl = window.URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = objectUrl;
      anchor.download = version.originalFileName || `dataset-v${version.versionNumber}`;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      window.setTimeout(() => window.URL.revokeObjectURL(objectUrl), 1000);
    } catch (error) {
      setDownloadError(error.message || 'Le téléchargement a échoué.');
    }
  };

  const profile = analysis?.profile;
  const profileDetails = profile?.details || {};
  const piiDetection = profile?.piiDetection || {};
  const versionsNewestFirst = [...versions].sort((a, b) => b.versionNumber - a.versionNumber);

  return (
    <div className="space-y-6">
      <section className="bg-slate-900 border border-slate-800 rounded-2xl p-5">
        <label className="block">
          <span className="text-sm font-medium text-slate-300">Projet actif</span>
          <select
            value={selectedProjectId || ''}
            onChange={(event) => onSelectProject(event.target.value)}
            className="mt-2 w-full bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100"
          >
            {projects.length === 0 && <option value="">Aucun projet disponible</option>}
            {projects.map((project) => (
              <option key={project.id} value={project.id}>{project.name}</option>
            ))}
          </select>
        </label>
        {!selectedProjectId && (
          <p className="text-sm text-slate-400 mt-3">Créez d'abord un projet dans l'onglet Projets.</p>
        )}
      </section>

      {selectedProjectId && (
        <>
          <section className="bg-slate-900 border border-slate-800 rounded-2xl p-5">
            <h3 className="text-lg font-semibold text-white flex items-center gap-2 mb-4">
              <Upload className="w-5 h-5 text-indigo-400" /> Importer un dataset
            </h3>
            <form onSubmit={handleUpload} className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              <label className="block">
                <span className="text-sm text-slate-300">Nom du dataset</span>
                <input
                  value={uploadName}
                  onChange={(event) => setUploadName(event.target.value)}
                  required
                  maxLength={120}
                  placeholder="Ex. Corpus documentaire support"
                  className="mt-1 w-full bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100"
                />
              </label>
              <label className="block">
                <span className="text-sm text-slate-300">Classification</span>
                <select
                  value={classification}
                  onChange={(event) => setClassification(event.target.value)}
                  className="mt-1 w-full bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100"
                >
                  <option value="PUBLIC" disabled={projectClassificationLevel > CLASSIFICATION_LEVELS.PUBLIC}>PUBLIC</option>
                  <option value="INTERNAL" disabled={projectClassificationLevel > CLASSIFICATION_LEVELS.INTERNAL}>INTERNAL</option>
                  <option value="CONFIDENTIAL" disabled={projectClassificationLevel > CLASSIFICATION_LEVELS.CONFIDENTIAL}>CONFIDENTIAL</option>
                  <option value="RESTRICTED" disabled={projectClassificationLevel > CLASSIFICATION_LEVELS.RESTRICTED}>RESTRICTED</option>
                </select>
              </label>
              <label className="block lg:col-span-2">
                <span className="text-sm text-slate-300">Description (facultative)</span>
                <input
                  value={uploadDescription}
                  onChange={(event) => setUploadDescription(event.target.value)}
                  maxLength={2000}
                  placeholder="Origine et périmètre du corpus..."
                  className="mt-1 w-full bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100"
                />
              </label>
              <label className="block lg:col-span-2">
                <span className="text-sm text-slate-300">Fichier (CSV, JSON, JSONL, TXT, MD, PDF — 50 Mo max)</span>
                <input
                  type="file"
                  accept=".csv,.json,.jsonl,.txt,.md,.pdf"
                  onChange={(event) => setUploadFile(event.target.files?.[0] || null)}
                  required
                  className="mt-1 w-full text-sm text-slate-300 file:mr-3 file:rounded-lg file:border-0 file:bg-slate-700 file:px-4 file:py-2 file:text-slate-100 hover:file:bg-slate-600"
                />
              </label>
              <div className="lg:col-span-2 flex flex-wrap items-center justify-between gap-3">
                <p className="text-xs text-slate-500">
                  Stockage local, version source immuable et empreinte SHA-256.
                </p>
                <button
                  type="submit"
                  disabled={uploading || !uploadName.trim() || !uploadFile}
                  className="rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-medium hover:bg-indigo-500 disabled:opacity-50"
                >
                  {uploading ? 'Import en cours...' : 'Importer le dataset'}
                </button>
              </div>
            </form>
            {uploadError && <p role="alert" className="mt-3 text-sm text-rose-300">{uploadError}</p>}
            {uploadSuccess && <p role="status" className="mt-3 text-sm text-emerald-300">{uploadSuccess}</p>}
          </section>

          <section className="bg-slate-900 border border-slate-800 rounded-2xl p-5">
            <div className="flex items-center justify-between gap-3 mb-4">
              <div>
                <h3 className="text-lg font-semibold text-white flex items-center gap-2">
                  <Database className="w-5 h-5 text-indigo-400" /> Datasets enregistrés
                </h3>
                <p className="text-xs text-slate-500 mt-1">Les fichiers ne quittent pas le stockage configuré pour le backend.</p>
              </div>
              <button
                onClick={loadDatasets}
                disabled={datasetsLoading}
                className="rounded-lg border border-slate-700 p-2 text-slate-300 hover:bg-slate-800 disabled:opacity-50"
                aria-label="Actualiser les datasets"
                title="Actualiser"
              >
                <RefreshCw className="h-4 w-4" />
              </button>
            </div>

            {datasetsError && <p role="alert" className="mb-3 text-sm text-rose-300">{datasetsError}</p>}
            {datasetsLoading ? (
              <p className="text-sm text-slate-400">Chargement des datasets...</p>
            ) : datasets.length === 0 ? (
              <p className="text-sm text-slate-400 py-4">Aucun dataset dans ce projet.</p>
            ) : (
              <div className="grid grid-cols-1 xl:grid-cols-2 gap-3">
                {datasets.map((dataset) => (
                  <button
                    key={dataset.id}
                    type="button"
                    onClick={() => setSelectedDatasetId(dataset.id)}
                    className={`rounded-xl border p-4 text-left transition ${selectedDatasetId === dataset.id ? 'border-indigo-500 bg-indigo-500/10' : 'border-slate-700 bg-slate-800/50 hover:bg-slate-800'}`}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <h4 className="font-semibold text-white truncate">{dataset.name}</h4>
                        <p className="text-xs text-slate-400 mt-1 truncate">
                          {dataset.latestVersion?.originalFileName || 'Fichier indisponible'}
                        </p>
                      </div>
                      <span className="shrink-0 rounded-full bg-slate-700 px-2 py-1 text-xs text-slate-300">
                        {dataset.dataClassification}
                      </span>
                    </div>
                    <div className="mt-3 flex items-center justify-between gap-2 text-xs text-slate-400">
                      <span>v{dataset.latestVersion?.versionNumber ?? '—'} · {formatBytes(dataset.latestVersion?.fileSizeBytes)}</span>
                      <span>{selectedDatasetId === dataset.id ? 'Sélectionné' : 'Ouvrir'}</span>
                    </div>
                  </button>
                ))}
              </div>
            )}
          </section>

          {selectedDataset && (
            <section className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-5">
              <div>
                <h3 className="text-lg font-semibold text-white">{selectedDataset.name}</h3>
                <p className="text-xs text-slate-400 mt-1">{selectedDataset.description || 'Aucune description'}</p>
              </div>

              <div className="flex flex-wrap gap-2">
                <button
                  onClick={handleProfile}
                  disabled={!selectedVersion || Boolean(analysis && !TERMINAL_ANALYSIS_STATES.has(analysis.status))}
                  className="rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-medium hover:bg-indigo-500 disabled:opacity-50"
                >
                  {analysis && !TERMINAL_ANALYSIS_STATES.has(analysis.status) ? 'Profilage en cours...' : 'Profiler la dernière version'}
                </button>
                <button
                  onClick={handleRedact}
                  disabled={!canRedact || preparationAwaitingDecision || Boolean(preparation && !TERMINAL_PREPARATION_STATES.has(preparation.status))}
                  title={!SUPPORTED_REDACTION_FORMATS.has(selectedExtension) ? 'PDF non pris en charge pour cette redaction' : ''}
                  className="rounded-xl border border-slate-700 px-4 py-2.5 text-sm font-medium text-slate-200 hover:bg-slate-800 disabled:opacity-50"
                >
                  {preparation && !TERMINAL_PREPARATION_STATES.has(preparation.status) ? 'Redaction en cours...' : 'Créer une version avec redaction ciblée'}
                </button>
              </div>

              {analysisError && <p role="alert" className="text-sm text-rose-300">{analysisError}</p>}
              {analysis && (
                <div className="rounded-xl border border-slate-700 bg-slate-800/50 p-4 space-y-3">
                  <div className="flex items-center justify-between gap-3">
                    <h4 className="font-semibold text-white">Profilage du dataset</h4>
                    <StatusPill status={analysis.status} />
                  </div>
                  {analysis.status === 'SUCCEEDED' && profile && (
                    <>
                      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
                        <ResultMetric label="Format" value={profile.format || '—'} />
                        <ResultMetric label="Enregistrements" value={profileDetails.recordCount ?? profileDetails.lineCount ?? '—'} />
                        <ResultMetric label="Colonnes" value={profileDetails.columnCount ?? '—'} />
                        <ResultMetric label="Pages / lignes" value={profileDetails.pageCount ?? profileDetails.lineCount ?? '—'} />
                        <ResultMetric label="E-mails détectés" value={piiDetection.emailOccurrences ?? 0} />
                        <ResultMetric label="Téléphones détectés" value={piiDetection.frenchPhoneOccurrences ?? 0} />
                      </div>
                      <p className="text-xs text-slate-400">
                        Détection indicative : {piiDetection.method || 'méthode inconnue'}.
                        Ce rapport n'est pas une anonymisation ni une garantie RGPD.
                      </p>
                      {Array.isArray(profileDetails.columns) && profileDetails.columns.length > 0 && (
                        <div className="overflow-x-auto">
                          <table className="w-full text-left text-xs">
                            <thead className="text-slate-400 border-b border-slate-700">
                              <tr><th className="py-2 pr-3">Colonne</th><th className="py-2 pr-3">Type</th><th className="py-2 pr-3">Vides</th><th className="py-2">Non vides</th></tr>
                            </thead>
                            <tbody>
                              {profileDetails.columns.slice(0, 20).map((column) => (
                                <tr key={column.name} className="border-b border-slate-800 text-slate-300">
                                  <td className="py-2 pr-3">{column.name}</td>
                                  <td className="py-2 pr-3">{column.inferredType || column.aggregateType || '—'}</td>
                                  <td className="py-2 pr-3">{column.emptyValues ?? '—'}</td>
                                  <td className="py-2">{column.nonEmptyValues ?? '—'}</td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                      )}
                    </>
                  )}
                  {analysis.errorMessage && <p className="text-sm text-rose-300">{analysis.errorMessage}</p>}
                </div>
              )}

              {preparationError && <p role="alert" className="text-sm text-rose-300">{preparationError}</p>}
              {preparation && (
                <div className="rounded-xl border border-slate-700 bg-slate-800/50 p-4 space-y-3">
                  <div className="flex items-center justify-between gap-3">
                    <h4 className="font-semibold text-white">Redaction ciblée</h4>
                    <StatusPill status={preparation.status} />
                  </div>
                  {redactionSummary && (
                    <div className="grid grid-cols-2 md:grid-cols-3 gap-3">
                      <ResultMetric label="E-mails remplacés" value={redactionSummary.replacedEmailOccurrences ?? 0} />
                      <ResultMetric label="Téléphones remplacés" value={redactionSummary.replacedFrenchPhoneOccurrences ?? 0} />
                      <ResultMetric label="Remplacements" value={redactionSummary.totalReplacements ?? 0} />
                    </div>
                  )}
                  {preparation.errorMessage && <p className="text-sm text-rose-300">{preparation.errorMessage}</p>}
                  {preparation.status === 'READY_FOR_REVIEW' && (
                    <div className="space-y-3">
                      <div className="flex gap-2 text-sm text-amber-200">
                        <AlertTriangle className="h-5 w-5 shrink-0" />
                        <p>La nouvelle version est candidate. Examinez son contenu avant approbation ; la classification n'a pas été réduite.</p>
                      </div>
                      <textarea
                        value={reviewComment}
                        onChange={(event) => setReviewComment(event.target.value)}
                        maxLength={1000}
                        rows={2}
                        placeholder="Commentaire de revue (facultatif)"
                        className="w-full rounded-xl border border-slate-700 bg-slate-800 px-3 py-2 text-sm text-slate-100"
                      />
                      <div className="flex flex-wrap gap-2">
                        <button
                          onClick={() => handleReview('approve')}
                          disabled={reviewBusy}
                          className="rounded-lg bg-emerald-700 px-4 py-2 text-sm font-medium hover:bg-emerald-600 disabled:opacity-50"
                        >
                          Approuver la version
                        </button>
                        <button
                          onClick={() => handleReview('reject')}
                          disabled={reviewBusy}
                          className="rounded-lg border border-rose-700 px-4 py-2 text-sm font-medium text-rose-300 hover:bg-rose-500/10 disabled:opacity-50"
                        >
                          Rejeter
                        </button>
                      </div>
                    </div>
                  )}
                  {preparation.status === 'APPROVED' && (
                    <p className="flex items-center gap-2 text-sm text-emerald-300">
                      <CheckCircle2 className="h-4 w-4" /> Version préparée approuvée.
                    </p>
                  )}
                  {preparation.status === 'REJECTED' && (
                    <p className="text-sm text-rose-300">Version préparée rejetée ; elle ne peut pas être utilisée en production.</p>
                  )}
                </div>
              )}

              <div>
                <h4 className="font-semibold text-white mb-3">Versions immuables</h4>
                {versionsLoading ? (
                  <p className="text-sm text-slate-400">Chargement des versions...</p>
                ) : versionsNewestFirst.length === 0 ? (
                  <p className="text-sm text-slate-400">Aucune version disponible.</p>
                ) : (
                  <div className="space-y-2">
                    {versionsNewestFirst.map((version) => (
                      <div
                        key={version.id}
                        className={`flex flex-wrap items-center justify-between gap-3 rounded-lg border p-3 ${selectedVersionNumber === version.versionNumber ? 'border-indigo-500 bg-indigo-500/5' : 'border-slate-700'}`}
                      >
                        <button
                          type="button"
                          onClick={() => setSelectedVersionNumber(version.versionNumber)}
                          className="min-w-0 text-left"
                        >
                          <p className="text-sm font-medium text-white">v{version.versionNumber} · {version.originalFileName}</p>
                          <p className="text-xs text-slate-500">{formatBytes(version.fileSizeBytes)} · {version.kind} · SHA-256 {version.sha256?.slice(0, 12)}…</p>
                          {version.kind === 'PREPARED' && <StatusPill status={version.reviewStatus} />}
                          {selectedVersionNumber === version.versionNumber && <span className="text-xs text-indigo-300">Version active</span>}
                        </button>
                        <button
                          onClick={() => handleDownload(version)}
                          className="inline-flex items-center gap-2 rounded-lg border border-slate-700 px-3 py-2 text-xs text-slate-200 hover:bg-slate-800"
                        >
                          <Download className="h-4 w-4" /> Télécharger
                        </button>
                      </div>
                    ))}
                  </div>
                )}
                {downloadError && <p role="alert" className="mt-2 text-sm text-rose-300">{downloadError}</p>}
                <form onSubmit={handleUploadNewVersion} className="mt-4 flex flex-wrap items-end gap-3 border-t border-slate-800 pt-4">
                  <label className="min-w-0 flex-1">
                    <span className="text-xs text-slate-400">Ajouter une nouvelle version au dataset sélectionné</span>
                    <input
                      type="file"
                      accept=".csv,.json,.jsonl,.txt,.md,.pdf"
                      onChange={(event) => setVersionFile(event.target.files?.[0] || null)}
                      required
                      className="mt-2 w-full text-sm text-slate-300 file:mr-3 file:rounded-lg file:border-0 file:bg-slate-700 file:px-3 file:py-2 file:text-slate-100"
                    />
                  </label>
                  <button
                    type="submit"
                    disabled={!versionFile || uploadingVersion}
                    className="rounded-lg border border-slate-700 px-4 py-2.5 text-sm text-slate-200 hover:bg-slate-800 disabled:opacity-50"
                  >
                    {uploadingVersion ? 'Import...' : 'Ajouter une version'}
                  </button>
                </form>
                {versionUploadError && <p role="alert" className="mt-2 text-sm text-rose-300">{versionUploadError}</p>}
                {versionUploadSuccess && <p role="status" className="mt-2 text-sm text-emerald-300">{versionUploadSuccess}</p>}
              </div>

              <section className="border-t border-slate-800 pt-5 space-y-4">
                <div>
                  <h4 className="text-lg font-semibold text-white flex items-center gap-2">
                    <Database className="h-5 w-5 text-indigo-400" /> Indexation RAG locale
                  </h4>
                  <p className="mt-1 text-xs text-slate-400">
                    Ollama génère les embeddings et Qdrant stocke les segments localement. Une version préparée doit être approuvée avant indexation.
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    onClick={handleRequestRagIndex}
                    disabled={!selectedVersionCanBeIndexed || !selectedVersion || ragIndexSubmitting || hasPendingRagIndex}
                    className="rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-medium hover:bg-indigo-500 disabled:opacity-50"
                  >
                    {ragIndexSubmitting || hasPendingRagIndex ? 'Indexation en cours...' : `Indexer la version v${selectedVersion?.versionNumber ?? '—'}`}
                  </button>
                  <button
                    onClick={loadRagIndexes}
                    disabled={ragIndexesLoading}
                    className="rounded-xl border border-slate-700 px-3 py-2.5 text-sm text-slate-300 hover:bg-slate-800 disabled:opacity-50"
                  >
                    Actualiser les index
                  </button>
                  {!selectedVersionCanBeIndexed && (
                    <span className="text-xs text-amber-300">Approbation humaine requise pour cette version préparée.</span>
                  )}
                </div>
                {ragIndexError && <p role="alert" className="text-sm text-rose-300">{ragIndexError}</p>}
                {ragIndexesLoading && <p className="text-xs text-slate-400">Lecture de l'état des index...</p>}
                {ragIndexes.length > 0 ? (
                  <div className="space-y-2">
                    {ragIndexes.map((index) => (
                      <div key={index.id} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-slate-700 bg-slate-800/50 p-3">
                        <div>
                          <div className="flex flex-wrap items-center gap-2">
                            <StatusPill status={index.status} />
                            <span className="text-xs text-slate-400">{index.embeddingModel}</span>
                          </div>
                          <p className="mt-1 text-xs text-slate-400">
                            {index.status === 'SUCCEEDED'
                              ? `${index.chunkCount} segments · ${index.vectorDimensions} dimensions`
                              : index.errorMessage || `Index ${index.id.slice(0, 8)}…`}
                          </p>
                        </div>
                        <span className="text-xs text-slate-500">
                          {index.completedAt ? new Date(index.completedAt).toLocaleString() : 'En attente'}
                        </span>
                      </div>
                    ))}
                  </div>
                ) : (
                  !ragIndexesLoading && <p className="text-sm text-slate-400">Aucun index créé pour cette version.</p>
                )}
              </section>

              <section className="border-t border-slate-800 pt-5 space-y-4">
                <div>
                  <h4 className="text-lg font-semibold text-white flex items-center gap-2">
                    <Search className="h-5 w-5 text-indigo-400" /> Recherche sémantique RAG
                  </h4>
                  <p className="mt-1 text-xs text-slate-400">
                    Recherche parmi les segments des index réussis du projet. Les résultats sont des passages sources, pas une réponse générée.
                  </p>
                </div>
                <form onSubmit={handleRagSearch} className="flex flex-col sm:flex-row gap-2">
                  <input
                    value={ragQuery}
                    onChange={(event) => setRagQuery(event.target.value)}
                    maxLength={4000}
                    placeholder="Ex. Où sont conservées les données clients ?"
                    className="min-w-0 flex-1 rounded-xl border border-slate-700 bg-slate-800 px-4 py-3 text-sm text-slate-100"
                  />
                  <button
                    type="submit"
                    disabled={!ragQuery.trim() || ragSearchLoading}
                    className="rounded-xl border border-slate-700 px-4 py-2.5 text-sm font-medium text-slate-200 hover:bg-slate-800 disabled:opacity-50"
                  >
                    {ragSearchLoading ? 'Recherche...' : 'Voir les passages'}
                  </button>
                  <button
                    type="button"
                    onClick={handleRagAnswer}
                    disabled={!ragQuery.trim() || ragAnswerLoading}
                    className="rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-medium hover:bg-indigo-500 disabled:opacity-50"
                  >
                    {ragAnswerLoading ? 'Génération...' : 'Répondre avec sources'}
                  </button>
                </form>
                {ragSearchError && <p role="alert" className="text-sm text-rose-300">{ragSearchError}</p>}
                {ragAnswerError && <p role="alert" className="text-sm text-rose-300">{ragAnswerError}</p>}
                {ragAnswer && (
                  <section className="rounded-xl border border-indigo-500/30 bg-indigo-500/5 p-4 space-y-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <h5 className="font-semibold text-white">Réponse basée sur les documents</h5>
                      <span className={`rounded-full px-2.5 py-1 text-xs ${ragAnswer.grounded ? 'bg-emerald-500/10 text-emerald-300' : 'bg-amber-500/10 text-amber-300'}`}>
                        {ragAnswer.grounded ? 'Citations reliées' : 'Information insuffisante'}
                      </span>
                    </div>
                    <p className="whitespace-pre-wrap text-sm leading-7 text-slate-100">{ragAnswer.answer}</p>
                    <p className="text-xs text-slate-500">
                      Modèle : {ragAnswer.chatModel} · Embeddings : {ragAnswer.embeddingModel}
                    </p>
                    {ragAnswer.citations?.length > 0 && (
                      <div className="border-t border-slate-700/70 pt-3 space-y-2">
                        <p className="text-xs font-semibold uppercase tracking-wide text-slate-400">Sources citées</p>
                        {ragAnswer.citations.map((citation) => (
                          <article key={citation.id} className="rounded-lg border border-slate-700 bg-slate-900/70 p-3">
                            <div className="flex flex-wrap items-center justify-between gap-2">
                              <p className="text-xs font-medium text-indigo-300">
                                [{citation.id}] {citation.fileName} · v{citation.versionNumber} · {citation.sourceLocator}
                              </p>
                              <span className="text-xs tabular-nums text-slate-400">
                                Score {(citation.score * 100).toFixed(1)} %
                              </span>
                            </div>
                            <p className="mt-2 whitespace-pre-wrap text-xs leading-5 text-slate-300">{citation.content}</p>
                            <p className="mt-2 text-[11px] text-slate-500">
                              Dataset {citation.datasetId} · Version {citation.datasetVersionId} · Segment {citation.chunkIndex}
                            </p>
                          </article>
                        ))}
                      </div>
                    )}
                    <p className="text-[11px] text-slate-500">
                      Les citations identifient les passages récupérés ; elles ne constituent pas une validation humaine de leur exactitude.
                    </p>
                  </section>
                )}
                {ragSearchResults && (
                  <div className="space-y-3">
                    <p className="text-xs text-slate-400">
                      {ragSearchResults.hits?.length ?? 0} passage(s) trouvé(s) · Embeddings : {ragSearchResults.embeddingModel}
                    </p>
                    {(ragSearchResults.hits || []).map((hit, index) => (
                      <article key={`${hit.datasetVersionId}-${hit.chunkIndex}-${index}`} className="rounded-xl border border-slate-700 bg-slate-800/50 p-4">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <p className="text-xs font-medium text-indigo-300">
                            {hit.fileName} · v{hit.versionNumber} · {hit.sourceLocator}
                          </p>
                          <span className="text-xs tabular-nums text-slate-400">
                            Score {(hit.score * 100).toFixed(1)} %
                          </span>
                        </div>
                        <p className="mt-3 whitespace-pre-wrap text-sm leading-6 text-slate-200">{hit.content}</p>
                        <p className="mt-3 text-[11px] text-slate-500">
                          Dataset {hit.datasetId} · Version {hit.datasetVersionId} · Segment {hit.chunkIndex}
                        </p>
                      </article>
                    ))}
                  </div>
                )}
              </section>
            </section>
          )}
        </>
      )}

      <p className="text-xs text-slate-500 flex items-start gap-2">
        <FileText className="h-4 w-4 shrink-0" />
        Le profilage ne modifie pas les fichiers. La redaction remplace uniquement les e-mails et numéros français reconnus ; ce n'est pas une anonymisation exhaustive.
      </p>
    </div>
  );
}

function ResultMetric({ label, value }) {
  return (
    <div className="rounded-lg border border-slate-700 bg-slate-900 p-3">
      <p className="text-xs text-slate-400">{label}</p>
      <p className="mt-1 text-lg font-semibold text-white">{value}</p>
    </div>
  );
}
