import React, { useCallback, useEffect, useState } from 'react';
import { useAppAuth } from './auth/AuthProvider.jsx';
import { apiFetch } from './api/client.js';
import { Activity, Database, Cpu, Terminal, Shield, Send, Play, CheckCircle2, FileText, Lock } from 'lucide-react';
import { LineChart, Line, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid } from 'recharts';

export default function App() {
  const auth = useAppAuth();
  const [jobs, setJobs] = useState([]);
  const [activeTab, setActiveTab] = useState('dashboard');
  const [chatMessage, setChatMessage] = useState('');
  const [chatLogs, setChatLogs] = useState([
    { sender: 'ai', text: "Bonjour ! Je suis votre Agent d'Entraînement. Tapez une commande pour lancer un Fine-Tuning local ou analyser un dataset." }
  ]);
  
  // États pour la section RGPD
  const [rawText, setRawText] = useState("Bonjour, je m'appelle Jean Dupont, mon email est jean.dupont@entreprise.fr et mon numéro de téléphone est le 06 12 34 56 78.");
  const [maskedText, setMaskedText] = useState("");
  const [isMasking, setIsMasking] = useState(false);

  const fetchJobs = useCallback(async () => {
    if (auth.oidcEnabled && !auth.isAuthenticated) return;
    try {
      const response = await apiFetch(
        '/api/training/jobs',
        { headers: { Accept: 'application/json' } },
        auth.accessToken,
      );
      if (!response.ok) {
        throw new Error(`API jobs: HTTP ${response.status}`);
      }
      setJobs(await response.json());
    } catch (error) {
      console.error("Erreur Backend Spring Boot:", error);
    }
  }, [auth.accessToken, auth.isAuthenticated, auth.oidcEnabled]);

  useEffect(() => {
    if (auth.oidcEnabled && !auth.isAuthenticated) return undefined;
    fetchJobs();
    const interval = setInterval(fetchJobs, 5000);
    return () => clearInterval(interval);
  }, [auth.isAuthenticated, auth.oidcEnabled, fetchJobs]);

  const handleStartTraining = async (jobName) => {
    try {
      const response = await apiFetch('/api/training/start', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          name: jobName || 'Model_Custom_Local',
          baseModel: 'Llama-3-8B',
          datasetPath: '/data/local_dataset.json',
          totalEpochs: 20
        })
      }, auth.accessToken);
      if (!response.ok) {
        throw new Error(`API training: HTTP ${response.status}`);
      }
      const data = await response.json();
      fetchJobs();
      setChatLogs(prev => [...prev, { sender: 'ai', text: `Job '${data.name}' lancé. Suivi dans le Dashboard.` }]);
    } catch (error) {
      console.error("Erreur lancement job:", error);
      setChatLogs(prev => [...prev, { sender: 'ai', text: "Le lancement du job a échoué. Vérifiez l'API et les droits du compte." }]);
    }
  };

  const handleMaskRgpd = () => {
    setIsMasking(true);
    // Simulation d'anonymisation RGPD locale
    setTimeout(() => {
      let result = rawText
        .replace(/Jean Dupont/g, "[NOM_ANONYMISÉ]")
        .replace(/jean\.dupont@entreprise\.fr/g, "[EMAIL_ANONYMISÉ]")
        .replace(/06\s?\d{2}\s?\d{2}\s?\d{2}\s?\d{2}/g, "[TEL_ANONYMISÉ]");
      setMaskedText(result);
      setIsMasking(false);
    }, 400);
  };

  const handleSendChat = (e) => {
    e.preventDefault();
    if (!chatMessage.trim()) return;
    const msg = chatMessage;
    setChatLogs(prev => [...prev, { sender: 'user', text: msg }]);
    setChatMessage('');

    setTimeout(() => {
      handleStartTraining('Model_Agent_' + Math.floor(Math.random() * 1000));
    }, 600);
  };

  const chartData = jobs.length > 0 ? jobs.map(j => ({
    epoch: j.currentEpoch,
    loss: j.currentLoss,
    accuracy: j.accuracy
  })) : [
    { epoch: 1, loss: 0.08, accuracy: 75 },
    { epoch: 5, loss: 0.06, accuracy: 85 },
    { epoch: 10, loss: 0.05, accuracy: 90 },
    { epoch: 15, loss: 0.04, accuracy: 95 },
    { epoch: 20, loss: 0.035, accuracy: 97 }
  ];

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
            Les jetons sont conservés dans le stockage de session du navigateur. Le backend contrôle les droits d'accès.
          </p>
        </section>
      </main>
    );
  }

  const accountLabel = auth.profile?.name || auth.profile?.email || auth.profile?.sub || 'Compte local';

  return (
    <div className="flex h-screen bg-slate-950 text-slate-100 font-sans">
      {/* Sidebar */}
      <aside className="w-64 bg-slate-900 border-r border-slate-800 p-6 flex flex-col justify-between">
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
          <nav className="space-y-2">
            <button onClick={() => setActiveTab('dashboard')} className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'dashboard' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}>
              <Activity className="w-5 h-5" /> Dashboard
            </button>
            <button onClick={() => setActiveTab('datasets')} className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'datasets' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}>
              <Database className="w-5 h-5" /> Datasets & RAG
            </button>
            <button onClick={() => setActiveTab('rgpd')} className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'rgpd' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}>
              <Shield className="w-5 h-5" /> RGPD / Anonymisation
            </button>
            <button onClick={() => setActiveTab('chat')} className={`w-full flex items-center gap-3 px-4 py-3 rounded-xl font-medium transition ${activeTab === 'chat' ? 'bg-indigo-600/20 text-indigo-400' : 'text-slate-400 hover:bg-slate-800'}`}>
              <Terminal className="w-5 h-5" /> Agent Trainer
            </button>
          </nav>
        </div>
        <div className="text-xs text-slate-500 text-center border-t border-slate-800 pt-4">
          {auth.oidcEnabled ? 'AI Factory • Accès protégé OIDC' : 'AI Factory • Développement local uniquement'}
        </div>
      </aside>

      {/* Main Content */}
      <main className="flex-1 p-8 overflow-y-auto">
        <header className="flex justify-between items-center mb-8">
          <div>
            <h2 className="text-2xl font-bold capitalize text-white">{activeTab.replace('-', ' & ')}</h2>
            <p className="text-sm text-slate-400">Gestion et orchestration locale des modèles et données</p>
          </div>
          <div className="flex items-center gap-4">
              <span className="flex items-center gap-2 px-3 py-1.5 bg-slate-800 text-slate-300 border border-slate-700 rounded-full text-xs font-medium">
              <span className="w-2 h-2 rounded-full bg-slate-400"></span> Services locaux — statut non vérifié
            </span>
            {auth.oidcEnabled && (
              <div className="flex items-center gap-2 text-xs text-slate-300">
                <span className="max-w-40 truncate">{accountLabel}</span>
                <button
                  onClick={() => auth.signOut()}
                  className="px-3 py-2 rounded-lg border border-slate-700 hover:bg-slate-800"
                >
                  Déconnexion
                </button>
              </div>
            )}
            <button onClick={() => handleStartTraining('Quick_Model')} className="bg-indigo-600 hover:bg-indigo-500 px-4 py-2.5 rounded-xl text-sm font-medium flex items-center gap-2 transition shadow-lg shadow-indigo-600/20">
              <Play className="w-4 h-4" /> Lancer un Entraînement
            </button>
          </div>
        </header>

        {/* Dashboard Tab */}
        {activeTab === 'dashboard' && (
          <div className="space-y-6">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
              <div className="bg-slate-900 border border-slate-800 p-6 rounded-2xl">
                <h3 className="text-slate-400 text-sm font-medium mb-2">Modèles Actifs</h3>
                <p className="text-3xl font-bold text-indigo-400">3 Local</p>
              </div>
              <div className="bg-slate-900 border border-slate-800 p-6 rounded-2xl">
                <h3 className="text-slate-400 text-sm font-medium mb-2">Dataset RGPD</h3>
                <p className="text-3xl font-bold text-emerald-400">1.2 GB <span className="text-xs font-normal text-slate-400">(Nettoyé)</span></p>
              </div>
              <div className="bg-slate-900 border border-slate-800 p-6 rounded-2xl">
                <h3 className="text-slate-400 text-sm font-medium mb-2">Statut Agent</h3>
                <p className="text-3xl font-bold text-indigo-400">Prêt</p>
              </div>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div className="bg-slate-900 border border-slate-800 p-6 rounded-2xl">
                <h3 className="text-lg font-semibold mb-4 text-white">Courbe de Perte (Loss)</h3>
                <div className="h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={chartData}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#334155" />
                      <XAxis dataKey="epoch" stroke="#94a3b8" />
                      <YAxis stroke="#94a3b8" />
                      <Tooltip contentStyle={{ backgroundColor: '#1e293b', borderColor: '#475569', borderRadius: '12px' }} />
                      <Line type="monotone" dataKey="loss" stroke="#f97316" strokeWidth={3} dot={{ fill: '#f97316' }} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </div>

              <div className="bg-slate-900 border border-slate-800 p-6 rounded-2xl">
                <h3 className="text-lg font-semibold mb-4 text-white">Précision du Modèle (Accuracy %)</h3>
                <div className="h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={chartData}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#334155" />
                      <XAxis dataKey="epoch" stroke="#94a3b8" />
                      <YAxis stroke="#94a3b8" domain={[0, 100]} />
                      <Tooltip contentStyle={{ backgroundColor: '#1e293b', borderColor: '#475569', borderRadius: '12px' }} />
                      <Line type="monotone" dataKey="accuracy" stroke="#3b82f6" strokeWidth={3} dot={{ fill: '#3b82f6' }} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* Datasets & RAG Tab */}
        {activeTab === 'datasets' && (
          <div className="space-y-6">
            <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6">
              <h3 className="text-lg font-semibold mb-4 text-white flex items-center gap-2">
                <Database className="w-5 h-5 text-indigo-400" /> Vector Database & Vectorisation Qdrant
              </h3>
              <p className="text-sm text-slate-400 mb-6">Explorez les collections vectorielles locales prêtes pour l'ingestion RAG.</p>
              
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className="bg-slate-800/50 border border-slate-700/50 p-4 rounded-xl flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <FileText className="w-8 h-8 text-indigo-400" />
                    <div>
                      <h4 className="font-semibold text-white">documents_techniques_v2.json</h4>
                      <p className="text-xs text-slate-400">450 chunks vectorisés • Qdrant Collection</p>
                    </div>
                  </div>
                  <span className="px-2.5 py-1 bg-emerald-500/20 text-emerald-400 rounded-full text-xs font-medium">Indexé</span>
                </div>
                <div className="bg-slate-800/50 border border-slate-700/50 p-4 rounded-xl flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <FileText className="w-8 h-8 text-indigo-400" />
                    <div>
                      <h4 className="font-semibold text-white">faq_interne_entreprise.csv</h4>
                      <p className="text-xs text-slate-400">120 chunks vectorisés • Qdrant Collection</p>
                    </div>
                  </div>
                  <span className="px-2.5 py-1 bg-emerald-500/20 text-emerald-400 rounded-full text-xs font-medium">Indexé</span>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* RGPD / Anonymisation Tab */}
        {activeTab === 'rgpd' && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 flex flex-col justify-between">
              <div>
                <h3 className="text-lg font-semibold mb-2 text-white flex items-center gap-2">
                  <Lock className="w-5 h-5 text-indigo-400" /> Données Brutes (Input PII)
                </h3>
                <p className="text-sm text-slate-400 mb-4">Saisie de démonstration. Cette simulation navigateur ne traite pas de fichier client et ne remplace pas le pipeline Python.</p>
                <textarea 
                  value={rawText}
                  onChange={(e) => setRawText(e.target.value)}
                  rows={6}
                  className="w-full bg-slate-800 border border-slate-700 rounded-xl p-4 text-slate-100 focus:outline-none focus:border-indigo-500 text-sm font-mono"
                />
              </div>
              <button 
                onClick={handleMaskRgpd}
                disabled={isMasking}
                className="mt-4 w-full bg-indigo-600 hover:bg-indigo-500 py-3 rounded-xl font-medium flex items-center justify-center gap-2 transition"
              >
                {isMasking ? "Simulation en cours..." : "Simuler un masquage (démo)"}
              </button>
            </div>

            <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 flex flex-col justify-between">
              <div>
                <h3 className="text-lg font-semibold mb-2 text-white flex items-center gap-2">
                  <Shield className="w-5 h-5 text-emerald-400" /> Texte Anonymisé (Résultat RGPD)
                </h3>
                <p className="text-sm text-slate-400 mb-4">Exemple illustratif uniquement ; la redaction réelle des datasets passe par le backend et exige une revue humaine.</p>
                <div className="w-full bg-slate-800/80 border border-slate-700 rounded-xl p-4 text-emerald-300 font-mono text-sm min-h-[148px] whitespace-pre-wrap">
                  {maskedText || "En attente de traitement..."}
                </div>
              </div>
              <div className="mt-4 flex items-center gap-2 text-xs text-slate-400">
                <CheckCircle2 className="w-4 h-4 text-emerald-400" /> Démo navigateur uniquement — ne constitue pas une anonymisation RGPD.
              </div>
            </div>
          </div>
        )}

        {/* Agent Trainer Tab */}
        {activeTab === 'chat' && (
          <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 h-[75vh] flex flex-col justify-between">
            <h3 className="text-lg font-semibold mb-4 text-white">Agent Trainer (Commandes en Langage Naturel)</h3>
            <div className="flex-1 overflow-y-auto space-y-4 pr-4 mb-4">
              {chatLogs.map((log, idx) => (
                <div key={idx} className={`flex ${log.sender === 'user' ? 'justify-end' : 'justify-start'}`}>
                  <div className={`max-w-xl p-4 rounded-2xl text-sm ${log.sender === 'user' ? 'bg-indigo-600 text-white shadow-lg shadow-indigo-600/20' : 'bg-slate-800 text-slate-200 border border-slate-700'}`}>
                    {log.text}
                  </div>
                </div>
              ))}
            </div>
            <form onSubmit={handleSendChat} className="flex gap-2">
              <input 
                type="text" 
                value={chatMessage} 
                onChange={(e) => setChatMessage(e.target.value)} 
                placeholder="Ex: Entraîne un modèle Llama sur le dataset RAG technique..." 
                className="flex-1 bg-slate-800 border border-slate-700 rounded-xl px-4 py-3 text-slate-100 focus:outline-none focus:border-indigo-500 text-sm"
              />
              <button type="submit" className="bg-indigo-600 hover:bg-indigo-500 px-6 py-3 rounded-xl font-medium flex items-center gap-2 transition shadow-lg shadow-indigo-600/20">
                <Send className="w-5 h-5" /> Envoyer
              </button>
            </form>
          </div>
        )}
      </main>
    </div>
  );
}
