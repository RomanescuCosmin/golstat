import type { ReactNode } from 'react';

interface PageLayoutProps {
  children: ReactNode;
  /** Coloana contextuala: in dreapta pe xl+, dedesubt (pe doua coloane cand e loc) pe ecrane mai mici. */
  rightRail?: ReactNode;
}

/** Containerul de continut al paginilor: continutul + rail-ul optional. */
export function PageLayout({ children, rightRail }: PageLayoutProps) {
  return (
    <div className="flex flex-col gap-4 xl:flex-row xl:items-start xl:gap-6">
      <div className="min-w-0 flex-1">{children}</div>
      {rightRail && (
        <aside className="grid min-w-0 gap-4 md:grid-cols-2 xl:w-80 xl:shrink-0 xl:grid-cols-1">{rightRail}</aside>
      )}
    </div>
  );
}
