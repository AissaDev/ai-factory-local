import React, { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Cpu,
  Database,
  FileText,
  Folder,
  Lock,
  LogOut,
  Plus,
  Shield,
  Terminal,
} from 'lucide-react';
import { useAppAuth } from './auth/AuthProvider.jsx';
import { apiFetch } from './api/client.js';
import DatasetStudio from './components/DatasetStudio.jsx';

async function readErrorMessage(response) {
  const payload = await response.json().catch(() => null);
  return payload?.message || payload?.error || `Requête refusée (HTTP ${response.status})`;
}

export default function App() {
  const auth = useAppAuth();
  const [activeTab, setActiveTab] = useState('dashboard');
  const [projects, setProjects] = useState([]);
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [projectsLoading, setProjectsLoading] = useState(false);
  const [projectsError, setProjectsError] = useState('');
  const [projectName, setProjectName] = useState('');
  const [projectDescription, setProjectDescription] = useState('');
  const [isCreatingProject, setIsCreatingProject] = useState(false);
  const [createProjectError, setCreateProjectError] = useState('');
  const [createProjectSuccess, setCreateProjectSuccess] = useState('');
  const [rawText, setRawText] = useState(
    "Exemple de test : contactez alex@example.test au 06 12 34 56 78.",
  );
  const [maskedText, setMaskedText] = useState('');
  const [isMasking, setIsMasking] = useState(false);

  const fetchProjects = useCallback(async () => {
    if (auth.oidcEnabled && !auth.isAuthenticated) {
      setProjects([]);
      return;
    }

    setProjectsLoading(true);
    setProjectsError('');
    try {
      const response = await apiFetch(
        '/api/projects',
        { headers: { Accept: 'application/json' } },
        auth.accessToken,
      );
      if (!response.ok) {
        throw new Error(await readErrorMessage(response));
      }
      const result = await response.json();
      setProjects(Array.isArray(result) ? result : []);
    } catch (error) {
      setProjectsError(error.message || 'Impossible de charger les projets.');
    } finally {
      setProjectsLoading(false);
    }
  }, [auth.accessToken, auth.isAuthenticated, auth.oidcEnabled]);

  useEffect(() => {
    if (auth.oidcEnabled && !auth.isAuthenticated) return undefined;
    fetchProjects();
    return undefined;
  }, [auth.isAuthenticated, auth.oidcEnabled, fetchProjects]);

  useEffect(() => {
    if (projects.length === 0) {
      setSelectedProjectId('');
      return;
    }
    if (!projects.some((project) => project.id === selectedProjectId)) {
      setSelectedProjectId(projects[0].id);
    }
  }, [projects, selectedProjectId]);

  const handleCreateProject = async (event) => {
    event.preventDefault();
    if (!projectName.trim() || isCreatingProject) return;

    setIsCreatingProject(true);
    setCreateProjectError('');
    setCreateProjectSuccess('');
    try {
      const response = await apiFetch(
        '/api/projects',
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify({
            name: projectName.trim(),
            description: projectDescription.trim() || null,
            defaultTeacherDataPolicy: 'LOCAL_ONLY',
            defaultDataClassification: 'INTERNAL',
          }),
        },
        auth.accessToken,
      );
      if (!response.ok) {
        throw new Error(await readErrorMessage(response));
      }

      const created = await response.json();
      setProjects((current) => [created, ...current.filter((project) => project.id !== created.id)]);
      setProjectName('');
      setProjectDescription('');
      setCreateProjectSuccess('Projet créé et enregistré.');
    } catch (error) {
      setCreateProjectError(error.message || 'La création du projet a échoué.');
    } finally {
      setIsCreatingProject(false);
    }
  };

  const handleMaskDemo = () => {
    setIsMasking(true);
    window.setTimeout(() => {
      const result = rawText
        .replace(/\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g, '[EMAIL_REDACTED]')
        .replace(/(?:(?:\+|00)33|0)\s*[1-9](?:[\s.-]*\d{2}){4}/g, '[PHONE_REDACTED]');
      setMaskedText(result);
      setIsMasking(false);
    }, 250);
  };

  if (auth.oidcEnabled && (auth.isLoading || auth.activeNavigator)) {
    return (
      <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center">
        <p className="text-sm text-slate-300">Vérification de la session sécurisée...</p>
      </main>
    );
  }

  if (auth.oidcEnabled && !auth.isAuthenticated) {
    return (
      <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-6">
        <section className="w-full max-w-md bg-slate-900 border border-slate-800 rounded-2xl p-8 text-center">
          <Cpu className="w-12 h-12 text-indigo-400 mx-auto mb-4" />
          <h1 className="text-2xl font-bold text-white mb-2">AI Factory Local</h1>
          <p className="text-sm text-slate-400 mb-6">
            Connectez-vous avec votre fournisseur d'identité pour accéder à vos projets.
          </p>
          {auth.error && (
            <p role="alert" className="text-sm text-rose-300 mb-4">
              {auth.configurationError
                ? auth.error.message
                : `Échec de l'authentification : ${auth.error.message}`}
            </p>
          )}
          <button
            onClick={() => auth.signIn()}
            disabled={auth.configurationError}
            className="w-full bg-indigo-600 hover:bg-indigo-500 disabled:opacity-40 disabled:cursor-not-allowed px-4 py-3 rounded-xl font-medium"
          >
            {auth.configurationError ? 'Configuration requise' : 'Se connecter'}
          </button>
          <p className="text-xs text-slate-500 mt-5">
            Le backend valide chaque jeton et limite les projets à leur propriétaire.
          </p>
        </section>
      </main>
    );
  }

  const accountLabel = auth.profile?.name || auth.profile?.email || auth.profile?.sub || 'Compte local';
  const localOnlyProjects = projects.filter(
    (project) => project.defaultTeacherDataPolicy === 'LOCAL_ONLY',
  ).length;

  return (
    <div className="flex min-h-screen bg-slate-950 text-slate-100 font-sans">
      <aside className="w-64 shrink-0 bg-slate-900 border-r border-slate-800 p-6 flex flex-col justify-between">
        <div>
          <div className="flex items-center gap-3 mb-8">
            <Cpu className="w-8 h-8 text-indigo-400" />
            <div>
              <h1 className="text-lg font-bold tracking-wider text-white">AI FACTORY</h1>
              <p className="text-xs text-indigo-400 font-medium">
                {auth.oidcEnabled ? 'OIDC Secure Mode' : 'Local Development Mode'}
              </p>
            </div>
          </div>
          <nav className="space-y-2" aria-label="Navigation principale">
            <button
              onClick={() => setActiveTab('dashboard')}
              className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'dashboard' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}
            >
              <Activity className="w-5 h-5" /> Projets
            </button>
            <button
              onClick={() => setActiveTab('datasets')}
              className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'datasets' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}
            >
              <Database className="w-5 h-5" /> Datasets & RAG
            </button>
            <button
              onClick={() => setActiveTab('rgpd')}
              className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'rgpd' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}
            >
              <Shield className="w-5 h-5" /> Préparation des données
            </button>
            <button
              onClick={() => setActiveTab('chat')}
              className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'chat' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}
            >
              <Terminal className="w-5 h-5" /> Copilote IA
            </button>
          </nav>
        </div>
        <div className="border-t border-slate-800 pt-4 text-xs text-slate-500">
          <p className="text-center mb-3">
            {auth.oidcEnabled ? 'Accès protégé OIDC' : 'Développement local uniquement'}
          </p>
          {auth.oidcEnabled && (
            <div className="flex items-center justify-between gap-2">
              <span className="truncate">{accountLabel}</span>
              <button
                onClick={() => auth.signOut()}
                aria-label="Se déconnecter"
                title="Se déconnecter"
                className="rounded-lg p-2 hover:bg-slate-800 text-slate-300"
              >
                <LogOut className="w-4 h-4" />
              </button>
            </div>
          )}
        </div>
      </aside>

      <main className="min-w-0 flex-1 p-6 lg:p-8">
        <header className="flex flex-wrap items-center justify-between gap-4 mb-8">
          <div>
            <h2 className="text-2xl font-bold text-white">
              {activeTab === 'dashboard' ? 'Mes projets' :
                activeTab === 'datasets' ? 'Datasets & RAG' :
                  activeTab === 'rgpd' ? 'Préparation des données' : 'Copilote IA'}
            </h2>
            <p className="text-sm text-slate-400">
              Les données et projets sont gérés par le backend local.
            </p>
          </div>
          <span className="px-3 py-1.5 bg-slate-800 text-slate-300 border border-slate-700 rounded-full text-xs font-medium">
            Services locaux — statut non vérifié
          </span>
        </header>

        {activeTab === 'dashboard' && (
          <div className="space-y-6">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              <MetricCard label="Projets accessibles" value={projectsLoading ? '…' : String(projects.length)} />
              <MetricCard label="Politique locale" value={projectsLoading ? '…' : String(localOnlyProjects)} />
              <MetricCard label="Fine-tuning réel" value="Non disponible" />
            </div>

            <section className="bg-slate-900 border border-slate-800 rounded-2xl p-6">
              <div className="flex flex-wrap items-center justify-between gap-3 mb-5">
                <div>
                  <h3 className="text-lg font-semibold text-white flex items-center gap-2">
                    <Folder className="w-5 h-5 text-indigo-400" /> Espaces de travail
                  </h3>
                  <p className="text-sm text-slate-400 mt-1">
                    En mode OIDC, cette liste est filtrée par le sujet du compte connecté.
                  </p>
                </div>
                <button
                  onClick={fetchProjects}
                  disabled={projectsLoading}
                  className="px-3 py-2 rounded-lg border border-slate-700 text-sm hover:bg-slate-800 disabled:opacity-50"
                >
                  Actualiser
                </button>
              </div>

              {projectsError && (
                <p role="alert" className="mb-4 text-sm text-rose-300">{projectsError}</p>
              )}

              {projectsLoading ? (
                <p className="text-sm text-slate-400">Chargement des projets...</p>
              ) : projects.length === 0 ? (
                <p className="text-sm text-slate-400 py-4">
                  Aucun projet accessible pour le moment. Créez votre premier espace de travail ci-dessous.
                </p>
              ) : (
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
                  {projects.map((project) => (
                    <article key={project.id} className="rounded-xl border border-slate-700 bg-slate-800/50 p-4">
                      <h4 className="font-semibold text-white">{project.name}</h4>
                      <p className="text-sm text-slate-400 mt-1">
                        {project.description || 'Aucune description'}
                      </p>
                      <div className="flex flex-wrap items-center justify-between gap-2 mt-4">
                        <div className="flex flex-wrap gap-2">
                          <span className="px-2 py-1 rounded-full bg-emerald-500/10 text-emerald-300 text-xs">
                            {project.defaultTeacherDataPolicy}
                          </span>
                          <span className="px-2 py-1 rounded-full bg-slate-700 text-slate-300 text-xs">
                            {project.defaultDataClassification}
                          </span>
                        </div>
                        <button
                          onClick={() => {
                            setSelectedProjectId(project.id);
                            setActiveTab('datasets');
                          }}
                          className="rounded-lg border border-indigo-500/40 px-3 py-1.5 text-xs font-medium text-indigo-300 hover:bg-indigo-500/10"
                        >
                          Ouvrir les datasets
                        </button>
                      </div>
                    </article>
                  ))}
                </div>
              )}
            </section>

            <section className="bg-slate-900 border border-slate-800 rounded-2xl p-6">
              <h3 className="text-lg font-semibold text-white mb-4">Créer un projet</h3>
              <form onSubmit={handleCreateProject} className="space-y-3">
                <label className="block">
                  <span className="text-sm text-slate-300">Nom du projet</span>
                  <input
                    value={projectName}
                    onChange={(event) => setProjectName(event.target.value)}
                    maxLength={120}
                    required
                    placeholder="Ex. Assistant documentaire interne"
                    className="mt-1 w-full bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100 focus:outline-none focus:border-indigo-500"
                  />
                </label>
                <label className="block">
                  <span className="text-sm text-slate-300">Description (facultative)</span>
                  <textarea
                    value={projectDescription}
                    onChange={(event) => setProjectDescription(event.target.value)}
                    maxLength={2000}
                    rows={2}
                    placeholder="Objectif et périmètre des données..."
                    className="mt-1 w-full bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100 focus:outline-none focus:border-indigo-500"
                  />
                </label>
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <p className="text-xs text-slate-500">
                    Valeurs sûres : LOCAL_ONLY · INTERNAL
                  </p>
                  <button
                    type="submit"
                    disabled={!projectName.trim() || isCreatingProject}
                    className="inline-flex items-center gap-2 bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 px-4 py-2.5 rounded-xl text-sm font-medium"
                  >
                    <Plus className="w-4 h-4" />
                    {isCreatingProject ? 'Création...' : 'Créer le projet'}
                  </button>
                </div>
              </form>
              {createProjectError && <p role="alert" className="text-sm text-rose-300 mt-3">{createProjectError}</p>}
              {createProjectSuccess && <p role="status" className="text-sm text-emerald-300 mt-3">{createProjectSuccess}</p>}
            </section>
          </div>
        )}

        {activeTab === 'datasets' && (
          <DatasetStudio
            projects={projects}
            selectedProjectId={selectedProjectId}
            onSelectProject={setSelectedProjectId}
            accessToken={auth.accessToken}
          />
        )}

        {activeTab === 'rgpd' && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <section className="bg-slate-900 border border-slate-800 rounded-2xl p-6">
              <h3 className="text-lg font-semibold text-white flex items-center gap-2">
                <Lock className="w-5 h-5 text-indigo-400" /> Prévisualisation de redaction — démonstration
              </h3>
              <p className="text-sm text-slate-400 my-3">
                Cette simulation navigateur n'envoie aucun contenu au backend et ne traite aucun fichier client.
                Pour les vrais datasets, utilisez le pipeline Python et sa revue humaine obligatoire.
              </p>
              <textarea
                value={rawText}
                onChange={(event) => setRawText(event.target.value)}
                rows={7}
                className="w-full bg-slate-800 border border-slate-700 rounded-xl p-4 text-slate-100 focus:outline-none focus:border-indigo-500 text-sm font-mono"
              />
              <button
                onClick={handleMaskDemo}
                disabled={isMasking}
                className="mt-4 w-full bg-indigo-600 hover:bg-indigo-500 py-3 rounded-xl font-medium disabled:opacity-50"
              >
                {isMasking ? 'Simulation...' : 'Simuler une redaction ciblée'}
              </button>
            </section>

            <section className="bg-slate-900 border border-slate-800 rounded-2xl p-6">
              <h3 className="text-lg font-semibold text-white flex items-center gap-2">
                <Shield className="w-5 h-5 text-emerald-400" /> Résultat de démonstration
              </h3>
              <p className="text-sm text-slate-400 my-3">
                Masquage local de chaînes e-mail/téléphone reconnues. Ce résultat n'est pas une anonymisation exhaustive
                et ne constitue pas une garantie de conformité RGPD.
              </p>
              <pre className="min-h-40 whitespace-pre-wrap break-words rounded-xl border border-slate-700 bg-slate-800/80 p-4 text-sm font-mono text-emerald-300">
                {maskedText || 'En attente de simulation...'}
              </pre>
            </section>
          </div>
        )}

        {activeTab === 'chat' && (
          <section className="bg-slate-900 border border-slate-800 rounded-2xl p-6">
            <h3 className="text-lg font-semibold text-white flex items-center gap-2">
              <Terminal className="w-5 h-5 text-indigo-400" /> Copilote IA — à intégrer
            </h3>
            <p className="text-sm text-slate-400 mt-2">
              Le copilote conversationnel et son registre d'outils ne sont pas encore connectés. Aucun message ne déclenche
              d'entraînement automatique ni d'action implicite.
            </p>
            <div className="mt-5 rounded-xl border border-slate-700 bg-slate-800/50 p-4 flex gap-3">
              <AlertTriangle className="w-5 h-5 text-amber-400 shrink-0" />
              <p className="text-sm text-slate-300">
                Le fine-tuning actuel n'est pas encore une chaîne de production validée. Les métriques simulées historiques
                ne sont pas affichées dans ce tableau de bord.
              </p>
            </div>
          </section>
        )}
      </main>
    </div>
  );
}

function MetricCard({ label, value }) {
  return (
    <div className="bg-slate-900 border border-slate-800 p-5 rounded-2xl">
      <h3 className="text-slate-400 text-sm font-medium mb-2">{label}</h3>
      <p className="text-2xl font-bold text-indigo-300">{value}</p>
    </div>
  );
}
