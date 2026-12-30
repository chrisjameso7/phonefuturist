/** Route-aware active section shared by desktop and mobile navigation. */
export function activeNavigation(url: URL): string | undefined {
 const path=url.pathname.replace(/\/+$/, '') || '/';
 if(path==='/')return 'home';
 if(path==='/labs'||path.startsWith('/labs/')||path==='/phones'||path.startsWith('/phones/')||path==='/interactive-leaks'||path.startsWith('/interactive-leaks/'))return 'lab';
 if(path==='/articles' && !url.searchParams.get('section')) return 'newsroom';
 const section=path==='/articles'?url.searchParams.get('section'):path.split('/')[1];
 return ['news','reports','leaks','analysis'].includes(section??'')?section!:undefined;
}
/** Resolve the shared category bar, account links and menu to the same destination. */
export function activePublicationNavigation(url: URL): string | undefined {
  const path = url.pathname.replace(/\/+$/, '');
  const section = activeNavigation(url);
  if (section === 'lab' && path.startsWith('/interactive-leaks')) return 'interactive';
  if (path === '/polls') return 'polls';
  if (path === '/newsletter' || path.startsWith('/newsletter/')) return 'newsletter';
  return section;
}
