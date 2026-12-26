import { useEffect, useRef } from 'react';
import { mount } from './heroMotion';

export default function Signature() {
  const host = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (host.current) return mount(host.current);
  }, []);
  return <div ref={host} className="signature-stage" aria-hidden="true" />;
}
