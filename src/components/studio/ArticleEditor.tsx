import {useInstrumentReady} from '../../lib/use-instrument-ready';
import { useEffect, useState } from 'react';
import {
  emptyArticle,
  sections,
  type ArticlePayload,
  type StudioArticle,
} from '../../lib/editorial';
import './studio.css';
import type {StudioAuthor} from '../../lib/studio-authors';
import RichArticleEditor from './RichArticleEditor';

type Props = {
  article: StudioArticle | null;
  roles: string[];
  userId: string;
  authors?: StudioAuthor[];
  currentAuthor?: StudioAuthor | null;
  directoryUnavailable?: boolean;
};

export default function ArticleEditor({
  article: initial,
  roles,
  userId,
  authors = [],
  currentAuthor = null,
  directoryUnavailable = false,
}: Props) {
 useInstrumentReady('ArticleEditor');
  const [article, setArticle] = useState(initial);
  const [draft, setDraft] = useState<ArticlePayload>(
    () => initial?.payload ?? {...emptyArticle(),byline:currentAuthor?.display_name || currentAuthor?.handle || ''},
  );
  const defaultByline = initial?.payload.byline ?? (currentAuthor?.display_name || currentAuthor?.handle || '');
  const matchedAuthor = authors.find(author=>(author.display_name || author.handle) === defaultByline);
  const [bylineMode,setBylineMode] = useState(matchedAuthor?.user_id ?? 'manual');
  const [manualByline,setManualByline] = useState(matchedAuthor ? '' : defaultByline);
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [reason, setReason] = useState('');
  const [uploading, setUploading] = useState(false);

  const admin = roles.includes('admin');
  const editor = admin || roles.includes('editor');
  const publisher =
    admin || roles.includes('publisher');

  const canEdit =
    editor || publisher ||
    ((!article || article.creator_id === userId) &&
      roles.includes('writer'));

  useEffect(() => {
    if (!dirty) return;

    const warn = (e: BeforeUnloadEvent) => {
      e.preventDefault();
    };

    window.addEventListener('beforeunload', warn);

    return () =>
      window.removeEventListener(
        'beforeunload',
        warn,
      );
  }, [dirty]);

  function change<K extends keyof ArticlePayload>(
    key: K,
    value: ArticlePayload[K],
  ) {
    setDraft((previous) => ({
      ...previous,
      [key]: value,
    }));

    setDirty(true);
  }

  /**
   * Tidy sources before they reach the server, which rejects the whole save if any source is off:
   * trims pasted spaces and line breaks, drops rows left empty, and names a source after its site
   * when the label is blank. Returns a readable error instead of a silent failure.
   */
  function prepare(d: ArticlePayload): { payload: ArticlePayload } | { error: string } {
    const sources = [];
    for (const [i, raw] of d.sources.entries()) {
      const url = (raw.url ?? '').trim();
      let label = (raw.label ?? '').trim();
      const note = (raw.note ?? '').trim();
      if (!url && !label && !note) continue;
      if (!url) return { error: `Source ${i + 1} needs a link.` };
      if (/^http:\/\//i.test(url)) return { error: `Source ${i + 1}: the link must start with https://, not http://.` };
      if (!/^https:\/\/[^\s<>/@:]+(:[0-9]+)?([/?#][^\s<>]*)?$/.test(url)) return { error: `Source ${i + 1}: that link isn't a valid https:// address.` };
      if (!label) { try { label = new URL(url).hostname.replace(/^www\./, ''); } catch { label = 'Source'; } }
      if (label.length > 200) return { error: `Source ${i + 1}: the name is too long (200 characters max).` };
      if (note.length > 1000) return { error: `Source ${i + 1}: the note is too long (1,000 characters max).` };
      sources.push({ ...raw, label, url, note });
    }
    return { payload: { ...d, sources } };
  }

  async function act(action: string) {
    setMessage('');
    const sendsDraft = ['save', 'create', 'save_publish'].includes(action);
    const prepared = sendsDraft ? prepare(draft) : null;
    if (prepared && 'error' in prepared) {
      setMessage(prepared.error);
      return;
    }
    setBusy(true);
    // Never leave the buttons stuck on "Publishing…": give up after 45 seconds and say so.
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 45_000);

    try {
      const response = await fetch('/studio/api', {
        method: 'POST',
        signal: controller.signal,
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          id: article?.id,
          version: article?.version,
          action,
          payload: prepared ? prepared.payload : { reason },
        }),
      });

      if (
        !response.headers
          .get('content-type')
          ?.includes('application/json')
      ) {
        throw new Error(
          'Your session may have expired. Sign in again in another tab before retrying; keep this draft open.',
        );
      }

      const result = await response.json();

      if (!response.ok) {
        throw new Error(
          result.error ?? 'The request failed.',
        );
      }

      if (!article) {
        setDirty(false);

        window.location.assign(
          '/studio/articles/' + result.data.id,
        );

        return;
      }

      const refreshed = await fetch(
        '/studio/api?id=' + article!.id,
      );

      if (!refreshed.ok) {
        throw new Error(
          'The action completed, but refresh failed. Reload before making further changes.',
        );
      }

      const current = await refreshed.json();

      setArticle(current.data);
      setDraft(current.data.payload);
      setDirty(false);
      setReason('');

      setMessage(
        action === 'save'
          ? 'Draft saved as a new revision.'
          : action === 'publish' || action === 'save_publish' ||
              action === 'override_publish'
            ? 'Published. The canonical article is now available.'
            : 'Action recorded.',
      );
    } catch (error) {
      setMessage(
        error instanceof DOMException && error.name === 'AbortError'
          ? 'The server took too long to answer. Your text is still here; try again.'
          : error instanceof Error
            ? error.message
            : 'Connection failed. Keep this page open; your unsaved text is retained.',
      );
    } finally {
      window.clearTimeout(timer);
      setBusy(false);
    }
  }

  return (
    <div className="studio-workspace">
      <div className="studio-top">
        <div>
          <span className="studio-state">
            {article?.state.replaceAll('_', ' ') ??
              'New draft'}
            {dirty ? ' · unsaved changes' : ''}
          </span>

          <h1>
            {article
              ? 'Edit article'
              : 'Write an article'}
          </h1>
        </div>

        <a href="/studio">All articles</a>
      </div>

      {message && (
        <p
          className="studio-message"
          role="status"
        >
          {message}
        </p>
      )}

      <p className="studio-help">
        Sources are optional. Add them when they support
        the article. Keep confidential identities,
        unpublished research and internal context in
        Private notes.
      </p>

      <div className="studio-columns">
        <main className="studio-editor-column">
          <fieldset
            disabled={!canEdit || busy}
            className="studio-fields"
          >
            <legend>Article</legend>

            <label>
              Headline

              <input
                maxLength={180}
                value={draft.title}
                onChange={(e) =>
                  change('title', e.target.value)
                }
              />
            </label>

            <label>
              Summary (optional)

              <textarea
                maxLength={500}
                rows={3}
                value={draft.summary}
                onChange={(e) =>
                  change('summary', e.target.value)
                }
              />
            </label>

            <label>Confidence (optional)
              <select value={draft.confidence??''} onChange={event=>change('confidence',(event.currentTarget.value||null) as ArticlePayload['confidence'])}>
                <option value="">None (use section default)</option><option value="confirmed">Confirmed</option><option value="reported">Reported</option><option value="rumor">Rumor</option>
              </select>
            </label>
            <div className="studio-pair">
              <label>
                Section

                <select
                  value={draft.section}
                  onChange={(e) =>
                    change(
                      'section',
                      e.target
                        .value as ArticlePayload['section'],
                    )
                  }
                >
                  {sections.map((section) => (
                    <option key={section}>
                      {section}
                    </option>
                  ))}
                </select>
              </label>

              <div className="studio-byline">
                <label>Author
                  <select aria-label="Author" value={bylineMode} onChange={event=>{
                    const value=event.target.value;setBylineMode(value);
                    change('byline',value==='manual'?manualByline:(authors.find(author=>author.user_id===value)?.display_name || authors.find(author=>author.user_id===value)?.handle || ''));
                  }}>
                    {authors.map(author=><option key={author.user_id} value={author.user_id}>{author.display_name || author.handle}{author.user_id===userId?' (you)':''}</option>)}
                    <option value="manual">Other — enter a byline</option>
                  </select>
                </label>
                {bylineMode==='manual' && <label>Public byline<input maxLength={160} value={draft.byline} onChange={event=>{setManualByline(event.target.value);change('byline',event.target.value);}} /></label>}
                {directoryUnavailable && <small>The author directory is unavailable. Your own profile and manual bylines remain available.</small>}
                {!currentAuthor && <small><a href="/account">Add your public profile</a> to use your name automatically.</small>}
              </div>
            </div>

            <label>
              URL slug (generated if blank)

              <input
                maxLength={120}
                pattern="[a-z0-9]+(-[a-z0-9]+)*"
                value={draft.slug}
                onChange={(e) =>
                  change('slug', e.target.value)
                }
              />
            </label>

            <small>
              Lowercase words separated by hyphens.
              After publication, headline and slug edits
              do not change the canonical URL.
            </small>

            <div className="studio-section-heading">
              <div>
                <h2>Article body</h2>
                <p>
                  Write and format the complete article.
                </p>
              </div>
            </div>

            <RichArticleEditor
              onUploadingChange={setUploading}
              blocks={draft.blocks}
              disabled={!canEdit || busy}
              onChange={(blocks) => {
                if (
                  JSON.stringify(blocks) ===
                  JSON.stringify(draft.blocks)
                ) {
                  return;
                }

                change('blocks', blocks);
              }}
            />

            <div className="studio-section-heading">
              <div>
                <h2>Sources</h2>
                <p>
                  Optional. Add public references when
                  they are relevant to the article.
                </p>
              </div>

              <span className="studio-count">
                {draft.sources.length}/30
              </span>
            </div>

            {draft.sources.length === 0 && (
              <p className="studio-empty">
                No sources added. You can still save and
                publish this article.
              </p>
            )}

            {draft.sources.map((source, index) => (
              <section
                className="studio-block"
                key={index}
              >
                <div className="studio-block-header">
                  <strong>
                    Source {index + 1}
                  </strong>

                  <button
                    type="button"
                    className="studio-secondary-action"
                    onClick={() =>
                      change(
                        'sources',
                        draft.sources.filter(
                          (_, itemIndex) =>
                            index !== itemIndex,
                        ),
                      )
                    }
                  >
                    Remove
                  </button>
                </div>

                <label>
                  Label

                  <input
                    maxLength={200}
                    value={source.label}
                    onChange={(e) =>
                      change(
                        'sources',
                        draft.sources.map(
                          (value, itemIndex) =>
                            index === itemIndex
                              ? {
                                  ...value,
                                  label:
                                    e.target.value,
                                }
                              : value,
                        ),
                      )
                    }
                  />
                </label>

                <label>
                  Source URL

                  <input
                    type="url"
                    maxLength={2048}
                    placeholder="https://"
                    value={source.url}
                    onChange={(e) =>
                      change(
                        'sources',
                        draft.sources.map(
                          (value, itemIndex) =>
                            index === itemIndex
                              ? {
                                  ...value,
                                  url:
                                    e.target.value,
                                }
                              : value,
                        ),
                      )
                    }
                  />
                </label>

                <label>
                  What this supports

                  <textarea
                    maxLength={1000}
                    rows={3}
                    value={source.note}
                    onChange={(e) =>
                      change(
                        'sources',
                        draft.sources.map(
                          (value, itemIndex) =>
                            index === itemIndex
                              ? {
                                  ...value,
                                  note:
                                    e.target.value,
                                }
                              : value,
                        ),
                      )
                    }
                  />
                </label>
              </section>
            ))}

            <button
              type="button"
              className="studio-add-source"
              disabled={draft.sources.length >= 30}
              onClick={() =>
                change('sources', [
                  ...draft.sources,
                  {
                    label: '',
                    url: '',
                    note: '',
                  },
                ])
              }
            >
              Add source
            </button>

            <div className="studio-section-heading">
              <div>
                <h2>Editorial notes</h2>
                <p>
                  Internal information and revision
                  context.
                </p>
              </div>
            </div>

            <label>
              Private notes

              <textarea
                rows={5}
                maxLength={12000}
                value={draft.privateNotes}
                onChange={(e) =>
                  change(
                    'privateNotes',
                    e.target.value,
                  )
                }
              />
            </label>

            <label>
              Change classification

              <select
                value={draft.changeKind}
                onChange={(e) =>
                  change(
                    'changeKind',
                    e.target
                      .value as ArticlePayload['changeKind'],
                  )
                }
              >
                {[
                  'initial',
                  'minor',
                  'update',
                  'correction',
                ].map((kind) => (
                  <option key={kind}>
                    {kind}
                  </option>
                ))}
              </select>
            </label>

            <label>
              Public correction/update note (optional)

              <textarea
                rows={4}
                maxLength={2000}
                value={draft.correctionNote}
                onChange={(e) =>
                  change(
                    'correctionNote',
                    e.target.value,
                  )
                }
              />
            </label>
          </fieldset>

          {canEdit && (
            <div className="studio-save-row">
              <button
                className="studio-save"
                disabled={busy || uploading}
                onClick={() =>
                  act(
                    article
                      ? 'save'
                      : 'create',
                  )
                }
              >
                {busy
                  ? 'Working…'
                  : article
                    ? 'Save new revision'
                    : 'Create draft'}
              </button>

              {message && <p className="studio-message studio-message-inline">{message}</p>}

              {dirty && (
                <span className="studio-unsaved">
                  Unsaved changes
                </span>
              )}
            </div>
          )}
        </main>

        <aside className="studio-sidebar">
          <div className="studio-sidebar-inner">
            <h2>Publishing</h2>
            {canEdit && <button className="studio-publish" disabled={busy || uploading} onClick={()=>act('save_publish')}>{uploading ? 'Finishing image upload…' : busy ? 'Publishing…' : 'Save and publish'}</button>}
            {message && <p className="studio-message studio-message-inline">{message}</p>}
            <p className="studio-help">No review required. Image descriptions, credits and sources are optional and can be added later.</p>

            {article ? (
              <>
                <p>
                  Revision {article.current_revision} ·
                  Version {article.version}
                </p>

                {article.canonical_path && (
                  <a
                    className="studio-public-link"
                    href={article.canonical_path}
                  >
                    Open{' '}
                    {article.withdrawn
                      ? 'withdrawn'
                      : 'published'}{' '}
                    article ↗
                  </a>
                )}

                <div className="studio-actions">
                  {canEdit && ['draft','changes_requested'].includes(article.state) && <button disabled={busy || dirty} onClick={()=>act('submit')}>Request review (optional)</button>}
                  {(editor || publisher) && ['submitted','approved'].includes(article.state) && <>
                    <button disabled={busy || dirty} onClick={()=>act('approve')}>Approve reviewed revision</button>
                    <button disabled={busy || dirty || reason.trim().length<5} onClick={()=>act('request_changes')}>Request changes</button>
                  </>}


                  <label>
                    Publication note / action reason

                    <textarea
                      rows={4}
                      maxLength={2000}
                      value={reason}
                      onChange={(e) =>
                        setReason(e.target.value)
                      }
                    />
                  </label>

                  {(canEdit || publisher) &&
                    article.public_revision && (
                      <button
                        disabled={
                          busy ||
                          dirty ||
                          reason.trim().length < 10
                        }
                        onClick={() =>
                          act('withdraw')
                        }
                      >
                        Withdraw with public notice
                      </button>
                    )}
                </div>

                <div className="studio-sidebar-section">
                  <h2>Activity</h2>

                  <ol className="studio-history">
                    {article.events.map((event) => (
                      <li key={event.id}>
                        <strong>
                          {event.action.replaceAll(
                            '_',
                            ' ',
                          )}
                        </strong>

                        {' · revision '}
                        {event.revision}

                        <br />

                        <time>
                          {new Date(
                            event.recorded_at,
                          )
                            .toISOString()
                            .slice(0, 16)
                            .replace('T', ' ')}{' '}
                          UTC
                        </time>

                        {event.message && (
                          <p>
                            {event.message}
                          </p>
                        )}
                      </li>
                    ))}
                  </ol>
                </div>

                <div className="studio-sidebar-section">
                  <h2>Saved revisions</h2>

                  <ol className="studio-history">
                    {article.revisions.map(
                      (revision) => (
                        <li
                          key={
                            revision.revision
                          }
                        >
                          Revision{' '}
                          {revision.revision}:{' '}
                          {revision.title}
                        </li>
                      ),
                    )}
                  </ol>
                </div>
              </>
            ) : (
              <p>
                Save a private draft or publish directly when you're ready.
                Drafts are private and never appear on
                the publication.
              </p>
            )}
          </div>
        </aside>
      </div>
    </div>
  );
}
