import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { Api } from './api';
import { App } from './App';
import './styles.css';

const api = new Api({ baseUrl: import.meta.env.VITE_API_URL ?? '', storage: sessionStorage });

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App api={api} />
  </StrictMode>,
);
