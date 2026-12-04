import { Taburi, type Tab } from '../ui/Taburi';

export type TabEchipa = 'prezentare' | 'rezultate' | 'meciuri' | 'jucatori';

const TABURI: Tab[] = [
  { id: 'prezentare', eticheta: 'Prezentare' },
  { id: 'rezultate', eticheta: 'Rezultate' },
  { id: 'meciuri', eticheta: 'Meciuri viitoare' },
  { id: 'jucatori', eticheta: 'Jucători' },
];

/** Tab-urile paginii echipei. */
export function TabsEchipa({ activ, onSchimba }: { activ: TabEchipa; onSchimba: (tab: TabEchipa) => void }) {
  return <Taburi taburi={TABURI} activ={activ} onSchimba={(id) => onSchimba(id as TabEchipa)} />;
}
