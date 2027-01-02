/** The HTML view: CodeMirror, as an actor of the element's machine. */
import { fromCallback, type CallbackActorLogic } from 'xstate';
import { logError } from '../../state/log-error';
import { checkContent } from './content-check';
import { cleanContent } from './content-schema';
import { formatSource } from './format-source';
import type { SourceView } from './source-view';
import type { HtmlEditorEvent, SourceCommand, SourceInput } from './up-html-editor.machine';

/** The actor; `place` is where in the element the view goes. */
export function sourceEditor(
    place: () => { parent: HTMLElement; root: ShadowRoot },
): CallbackActorLogic<SourceCommand, SourceInput, HtmlEditorEvent> {
    return fromCallback<SourceCommand, SourceInput, HtmlEditorEvent>(
        ({ input, receive, sendBack }) => {
            let view: SourceView | undefined;
            receive((command) => {
                if (command.type === 'focus') {
                    view?.focus();
                    return;
                }
                try {
                    view = input.module?.createSourceView({
                        ...place(),
                        text: formatSource(cleanContent(command.value)),
                        changed: (text) => {
                            const { html, lost } = checkContent(text);
                            sendBack({ type: 'content.changed', html, lost });
                        },
                    });
                } catch (error) {
                    logError('The HTML view failed.', error);
                    sendBack({ type: 'source.failed' });
                }
            });
            sendBack({ type: 'source.started' });
            return () => {
                view?.destroy();
            };
        },
    );
}
