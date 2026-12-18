import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { FUNCTII } from '../../config/functii';

/** Link spre pagina jucatorului; cu sectiunea Jucatori oprita ramane doar textul. */
export function LinkJucator({ playerId, className, children }: { playerId: number; className?: string; children: ReactNode }) {
  if (!FUNCTII.jucatori) {
    return <span className={className?.replace(/\S*hover:\S+/g, '').trim()}>{children}</span>;
  }
  return (
    <Link to={`/jucator/${playerId}`} className={className}>
      {children}
    </Link>
  );
}
