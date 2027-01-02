import {
    css,
    html,
    nothing,
    type PropertyDeclarations,
    type PropertyValues,
    type TemplateResult,
} from 'lit';
import { keyed } from 'lit/directives/keyed.js';
import { fromCallback } from 'xstate';
import type { Messages } from '../../lib/i18n';
import { isComposing } from '../../lib/keyboard';
import { UpElement } from '../../lib/up-element';
import { ActorController } from '../../state/actor-controller';
import { supply } from '../../state/supply';
import { isAlternativeText, isLinkAddress, isNewImageAddress, normalizeAddress } from './addresses';
import { checkContent, type LostPart } from './content-check';
import { cleanContent } from './content-schema';
import { formatSource } from './format-source';
import { HTML_EDITOR_MESSAGES } from './messages';
import { sourceEditor } from './source-editor';
import { textEditor } from './text-editor';
import {
    htmlEditorMachine,
    type DialogName,
    type DialogValues,
    type FocusTarget,
    type HtmlEditorEvent,
    type HtmlEditorMachine,
    type Refusal,
    type ToolState,
} from './up-html-editor.machine';

type Fields = Readonly<Record<string, string>>;

const DIALOGS: readonly DialogName[] = ['link', 'image', 'caption'];

/** Why the dialog can't be applied with these values, if there is a reason. */
function refusalOf(
    dialog: DialogName,
    fields: Fields,
    attributes: DialogValues,
): Refusal | undefined {
    const address = normalizeAddress(fields['address'] ?? '');
    if (dialog === 'link') {
        return isLinkAddress(address) ? undefined : 'link-address';
    }
    if (dialog === 'image') {
        if (!isNewImageAddress(address) && address !== attributes['src']) {
            return 'image-address';
        }
        return isAlternativeText((fields['description'] ?? '').trim())
            ? undefined
            : 'image-description';
    }
    return undefined;
}

/** Details of the `up-content-changed` event. */
export interface ContentChangedDetail {
    html: string;
}

/**
 * An editor for the HTML of a form's text box.
 *
 * ```html
 * <up-html-editor context-path="/uPortal" label="Content">
 *   <textarea name="content">…</textarea>
 * </up-html-editor>
 * ```
 *
 * The text box stays in the page and holds the value that the form sends. Without the component it
 * is a plain text box for the HTML. With it, the box is hidden and gets the editor's HTML whenever
 * the content changes; content that nobody changes stays as it was stored.
 *
 * The editor writes only what `content-schema.ts` lists. A notice names what stored content has
 * besides, before a save removes it. The HTML view shows and takes HTML, and what is typed there
 * goes through the same schema.
 *
 * Keyboard: the toolbar is one stop for Tab, and arrow keys, Home and End move in it. Alt+F10 goes
 * from the text to the toolbar and Escape goes back. In a table Tab goes from cell to cell and
 * leaves after the last one; in a list it indents where that is possible.
 *
 * Attributes: those of {@link UpElement}, and `label`, the name of the text for screen readers.
 *
 * Events: `up-content-changed` with the new HTML.
 *
 * Styling: the parts `toolbar`, `text`, `source`, `dialog` and `notice`, and the custom properties
 * `--up-html-editor-border`, `--up-html-editor-toolbar-bg`, `--up-html-editor-pressed-bg`,
 * `--up-html-editor-min-size` and `--up-html-editor-max-size`.
 */
export class UpHtmlEditor extends UpElement {
    static override properties: PropertyDeclarations = {
        label: {},
    };

    static override styles = [
        ...UpElement.styles,
        css`
            :host {
                --_border: var(--up-html-editor-border, 1px solid var(--border-color));
                border: var(--_border);
            }

            /* The page's own styles must not show the text box again */
            ::slotted([hidden]) {
                display: none !important;
            }

            .toolbar {
                display: flex;
                flex-wrap: wrap;
                gap: var(--spacer-1);
                padding: var(--spacer-1);
                background: var(--up-html-editor-toolbar-bg, var(--bg-1));
                border-block-end: var(--_border);
            }

            .group {
                display: flex;
                flex-wrap: wrap;
                padding-inline-end: var(--spacer-1);
                border-inline-end: var(--_border);
            }

            .group:last-child {
                border-inline-end: 0;
            }

            .tool {
                min-inline-size: max(24px, calc(2 * var(--up-rem)));
                min-block-size: max(24px, calc(2 * var(--up-rem)));
                padding: 0 var(--spacer-1);
                color: inherit;
                white-space: nowrap;
                background: transparent;
                border: 1px solid transparent;
            }

            .tool:hover {
                border-color: currentColor;
            }

            .tool[aria-pressed='true'] {
                background: var(--up-html-editor-pressed-bg, var(--bg-3));
                border-color: currentColor;
            }

            .tool[aria-disabled='true'] {
                cursor: default;
                border-color: transparent;
                opacity: 0.5;
            }

            .tool:focus-visible {
                outline: 2px solid currentColor;
                outline-offset: 1px;
            }

            /* Symbols, not text: the button's name says what it does */
            .mirror-rtl {
                display: inline-block;
            }

            [data-glyph]::before {
                content: attr(data-glyph);
            }

            [data-tool='bold'] {
                font-weight: bold;
            }

            [data-tool='italic'] {
                font-style: italic;
            }

            [data-tool='strike'] {
                text-decoration: line-through;
            }

            .text,
            .source {
                min-block-size: var(--up-html-editor-min-size, calc(12 * var(--up-rem)));
                max-block-size: var(--up-html-editor-max-size, 70vh);
                overflow: auto;
            }

            .panel {
                display: grid;
                gap: var(--spacer-2);
                padding: var(--spacer-3);
                border-block-end: var(--_border);
            }

            .panel p {
                margin: 0;
            }

            .actions {
                display: flex;
                gap: var(--spacer-2);
            }

            .result {
                max-block-size: calc(20 * var(--up-rem));
                overflow: auto;
                white-space: pre-wrap;
            }

            .ProseMirror {
                position: relative;
                min-block-size: inherit;
                padding: var(--spacer-3);
                overflow-wrap: break-word;
                white-space: break-spaces;
                font-variant-ligatures: none;
            }

            .ProseMirror:focus-visible {
                outline: 2px solid currentColor;
                outline-offset: -2px;
            }

            .ProseMirror pre {
                white-space: pre-wrap;
            }

            .ProseMirror li {
                position: relative;
            }

            .ProseMirror li > p {
                margin-block-end: 0;
            }

            .ProseMirror img {
                max-inline-size: 100%;
            }

            .ProseMirror table {
                margin-block-end: var(--spacer-3);
                border-collapse: collapse;
            }

            .ProseMirror th,
            .ProseMirror td {
                min-inline-size: calc(3 * var(--up-rem));
                padding: var(--spacer-1) var(--spacer-2);
                border: 1px solid var(--border-color);
            }

            .ProseMirror :is(th, td) > p {
                margin: 0;
            }

            .ProseMirror .selectedCell,
            .ProseMirror .ProseMirror-selectednode {
                outline: 2px solid currentColor;
            }

            .ProseMirror-separator {
                display: inline;
            }

            .ProseMirror-gapcursor {
                position: absolute;
                display: none;
                pointer-events: none;
            }

            .ProseMirror-focused .ProseMirror-gapcursor {
                display: block;
            }

            .ProseMirror-gapcursor::after {
                position: absolute;
                inset-block-start: -2px;
                display: block;
                inline-size: 20px;
                border-block-start: 1px solid currentColor;
                content: '';
            }
        `,
    ];

    declare label: string | undefined;

    readonly #machine: ActorController<HtmlEditorMachine> = new ActorController(
        this,
        supply(
            htmlEditorMachine.provide({
                actors: {
                    text: textEditor(() => this.#place('.text')),
                    source: sourceEditor(() => ({
                        parent: this.#place('.source'),
                        root: this.shadowRoot!,
                    })),
                    page: fromCallback<HtmlEditorEvent, undefined, HtmlEditorEvent>(() =>
                        this.#listenToPage(),
                    ),
                },
            }),
            {
                // At once, because the page's form may be sent before the next render
                write: (_, { html: value }) => {
                    if (this.#box) {
                        this.#box.value = value;
                    }
                },
            },
        ),
        {
            events: { 'content.changed': 'up-content-changed' },
            effects: {
                'focus.requested': ({ target }) => {
                    this.#focus(target);
                },
            },
        },
    );
    /** The text box whose content is being edited. */
    #box: HTMLTextAreaElement | null | undefined;

    constructor() {
        super();
        // In a window around the editor, Escape would close it and lose what was typed
        this.addEventListener('keydown', (event) => {
            if (event.key === 'Escape') {
                event.stopPropagation();
            }
        });
    }

    /** The content's HTML, as stored until someone changes it. */
    get value(): string {
        return this.#machine.latest?.context.value ?? '';
    }

    protected override get defaultMessages(): Messages {
        return HTML_EDITOR_MESSAGES;
    }

    #text(key: string, ...args: (string | number)[]): string {
        return this.msg(`html.editor.${key}`, ...args);
    }

    get #textarea(): HTMLTextAreaElement | null {
        return this.querySelector('textarea');
    }

    override disconnectedCallback(): void {
        // Before the actors stop: what they know has to survive a move in the page
        this.#machine.send({ type: 'element.leaves' });
        super.disconnectedCallback();
    }

    protected override updated(changed: PropertyValues<this>): void {
        super.updated(changed);
        // Until the page is parsed, the text box may hold only a part of its content
        if (
            this.isConnected &&
            document.readyState !== 'loading' &&
            this.#machine.snapshot.context.value === undefined
        ) {
            this.#read();
        }
        this.#label('.ProseMirror', this.label || this.#text('label'));
        this.#label('.cm-content', this.#text('source.label'));
    }

    /** Names an editor, whose element isn't from the template. */
    #label(selector: string, label: string): void {
        const edited = this.renderRoot.querySelector(selector);
        if (edited !== null && edited.getAttribute('aria-label') !== label) {
            edited.setAttribute('aria-label', label);
        }
    }

    #focus(target: FocusTarget): void {
        switch (target) {
            case 'dialog':
                this.renderRoot.querySelector<HTMLElement>('.panel input')?.focus();
                break;
            case 'refused':
                this.renderRoot.querySelector<HTMLElement>('.panel [aria-invalid]')?.focus();
                break;
            case 'tool':
                this.#tools()[this.#machine.snapshot.context.tool]?.focus();
                break;
            case 'source-tool':
                if (this.#hasFocus()) {
                    this.renderRoot.querySelector<HTMLElement>('[data-tool="source"]')?.focus();
                }
                break;
            case 'source':
                if (this.#hasFocus()) {
                    this.#machine.send({ type: 'focus.back' });
                }
                break;
            default:
                this.#machine.send({ type: 'focus.back' });
        }
    }

    /** Whether nobody has moved on to something else on the page or in the editor. */
    #hasFocus(): boolean {
        let active = document.activeElement;
        while (active !== null && active !== this && active.shadowRoot?.activeElement) {
            active = active.shadowRoot.activeElement;
        }
        if (active !== this) {
            return active === null || active === document.body;
        }
        const inside = this.shadowRoot?.activeElement ?? null;
        return inside === null || inside.closest('.toolbar') !== null;
    }

    /** Reads the text box: at the start, when there is another one and when the form is reset. */
    #read(): void {
        const textarea = this.#textarea;
        this.#box = textarea;
        if (textarea !== null) {
            textarea.hidden = true;
        }
        const value = textarea?.value ?? '';
        this.#machine.send({ type: 'content.opened', value, lost: checkContent(value).lost });
    }

    readonly #slotChanged = (): void => {
        const textarea = this.#textarea;
        if (this.#box !== undefined && textarea !== null && textarea !== this.#box) {
            this.#read();
        }
    };

    /** Listens to the page's form while the element is in the page. */
    #listenToPage(): () => void {
        const parsed = (): void => {
            this.requestUpdate();
        };
        const reset = (event: Event): void => {
            if (event.target === this.#box?.form) {
                // The form's fields change after the event
                setTimeout(() => {
                    if (this.isConnected && this.#box?.value !== this.value) {
                        this.#read();
                    }
                });
            }
        };
        // The document or shadow root of the element, where the events of the form end
        const root = this.getRootNode();
        document.addEventListener('DOMContentLoaded', parsed);
        root.addEventListener('reset', reset);
        root.addEventListener('submit', this.#pageSubmit, { capture: true });
        return () => {
            document.removeEventListener('DOMContentLoaded', parsed);
            root.removeEventListener('reset', reset);
            root.removeEventListener('submit', this.#pageSubmit, { capture: true });
        };
    }

    /** Applies what was typed in an open dialog, or stops the page's form when that is refused. */
    readonly #pageSubmit = (event: Event): void => {
        const panel = this.renderRoot.querySelector<HTMLFormElement>('.panel');
        if (event.target !== this.#box?.form || panel === null) {
            return;
        }
        const fields = [...panel.querySelectorAll('input')];
        if (fields.some((field) => field.value !== field.defaultValue) && !this.#apply(panel)) {
            event.preventDefault();
            event.stopImmediatePropagation();
        }
    };

    #place(selector: string): HTMLElement {
        const place = this.renderRoot.querySelector<HTMLElement>(selector);
        if (place === null) {
            throw new Error(`up-html-editor has no ${selector}`);
        }
        return place;
    }

    readonly #textKeydown = (event: KeyboardEvent): void => {
        if (!isComposing(event) && event.altKey && event.key === 'F10') {
            event.preventDefault();
            const { tool } = this.#machine.snapshot.context;
            this.#machine.send({ type: 'tool.focused', position: tool });
        }
    };

    #tools(): HTMLElement[] {
        return [...this.renderRoot.querySelectorAll<HTMLElement>('.tool')];
    }

    /**
     * Makes the editor read the current selection before the focus leaves the text. On a busy page,
     * the browser's own event can come after the click, and the button would then act on the old
     * selection.
     */
    readonly #toolbarMousedown = (): void => {
        document.dispatchEvent(new Event('selectionchange'));
    };

    readonly #toolbarKeydown = (event: KeyboardEvent): void => {
        const { tool } = this.#machine.snapshot.context;
        const last = this.#tools().length - 1;
        const forward = this.dir === 'rtl' ? 'ArrowLeft' : 'ArrowRight';
        const back = this.dir === 'rtl' ? 'ArrowRight' : 'ArrowLeft';
        const moves: Record<string, number> = {
            [forward]: tool === last ? 0 : tool + 1,
            [back]: tool === 0 ? last : tool - 1,
            Home: 0,
            End: last,
        };
        const target = moves[event.key];
        if (target !== undefined) {
            event.preventDefault();
            this.#machine.send({ type: 'tool.focused', position: target });
        } else if (event.key === 'Escape') {
            event.preventDefault();
            this.#machine.send({ type: 'focus.back' });
        } else if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
            // WebKit would move the cursor in the text, and the focus with it
            event.preventDefault();
        }
    };

    /**
     * In WebKit the selection in the text still takes what is typed while something else has the
     * focus, such as a button of the toolbar. This event comes before each change, by a key or not.
     */
    readonly #textBeforeinput = (event: InputEvent): void => {
        if (!this.shadowRoot?.activeElement?.closest('.text')) {
            event.preventDefault();
            event.stopImmediatePropagation();
        }
    };

    readonly #dialogKeydown = (event: KeyboardEvent): void => {
        if (event.key === 'Escape' && !isComposing(event)) {
            event.preventDefault();
            this.#machine.send({ type: 'dialog.close', focus: true });
        }
    };

    /** Applies the open dialog, or says why not. Returns whether it was applied. */
    #apply(panel: HTMLFormElement, user = false): boolean {
        const dialog = this.#dialog;
        if (dialog === undefined) {
            return true;
        }
        const fields: Record<string, string> = {};
        for (const { name, value } of panel.querySelectorAll('input')) {
            fields[name] = value;
        }
        const { attributes } = this.#machine.snapshot.context.target;
        const refusal = refusalOf(dialog, fields, attributes);
        this.#machine.send(
            refusal === undefined
                ? { type: 'dialog.apply', dialog, fields, focus: user }
                : { type: 'dialog.refuse', refusal, focus: !user },
        );
        return refusal === undefined;
    }

    get #dialog(): DialogName | undefined {
        const { snapshot } = this.#machine;
        return DIALOGS.find((dialog) => snapshot.matches({ editing: { dialog } }));
    }

    override render(): TemplateResult {
        const snapshot = this.#machine.snapshot;
        const source = snapshot.matches({ editing: 'source' });
        return html`
            <div
                class="toolbar"
                part="toolbar"
                role="toolbar"
                aria-label=${this.#text('toolbar')}
                @mousedown=${this.#toolbarMousedown}
                @keydown=${this.#toolbarKeydown}
            >
                ${source ? this.#renderSourceTool() : this.#renderTools()}
            </div>
            ${keyed(snapshot.context.target.id, this.#renderDialog())} ${this.#renderNotice()}
            <p id="keys" class="visually-hidden">${this.#text('keys')}</p>
            <div
                class="text"
                part="text"
                ?hidden=${source}
                @keydown=${this.#textKeydown}
                @beforeinput=${{ handleEvent: this.#textBeforeinput, capture: true }}
            ></div>
            <div
                class="source"
                part="source"
                dir="ltr"
                aria-busy=${snapshot.matches({ editing: { source: 'loading' } }) ? 'true' : nothing}
                ?hidden=${!source}
                @keydown=${this.#textKeydown}
            ></div>
            <slot @slotchange=${this.#slotChanged}></slot>
        `;
    }

    #renderTools(): TemplateResult | typeof nothing {
        const { tools, tool } = this.#machine.snapshot.context;
        if (tools.length === 0) {
            return nothing;
        }
        const last = tools.flat().length;
        let index = 0;
        return html`${tools.map(
                (group) =>
                    html`<div class="group">
                        ${group.map((button) => this.#renderTool(button, index++, tool))}
                    </div>`,
            )}
            <div class="group">
                <button
                    type="button"
                    class="tool"
                    data-tool="source"
                    tabindex=${tool === last ? 0 : -1}
                    @click=${() => {
                        this.#machine.send({ type: 'source.show' });
                    }}
                >
                    ${this.#text('source')}
                </button>
            </div>`;
    }

    #renderTool(button: ToolState, position: number, tool: number): TemplateResult {
        const name = this.#text(
            button.message,
            ...(button.argument === undefined ? [] : [button.argument]),
        );
        const { pressed } = button;
        return html`<button
            type="button"
            class="tool"
            data-tool=${button.name}
            title=${name}
            aria-label=${name}
            aria-pressed=${pressed === undefined ? nothing : String(pressed)}
            aria-disabled=${button.enabled ? nothing : 'true'}
            tabindex=${position === tool ? 0 : -1}
            @click=${() => {
                this.#machine.send({ type: 'tool.used', name: button.name, position });
            }}
        >
            <span
                aria-hidden="true"
                class=${button.mirrored ? 'mirror-rtl' : nothing}
                data-glyph=${button.glyph}
            ></span>
        </button>`;
    }

    #renderSourceTool(): TemplateResult {
        return html`<button
            type="button"
            class="tool"
            data-tool="source-done"
            @click=${() => {
                this.#machine.send({ type: 'source.hide' });
            }}
        >
            ${this.#text('source.done')}
        </button>`;
    }

    #renderDialog(): TemplateResult | typeof nothing {
        const dialog = this.#dialog;
        if (dialog === undefined) {
            return nothing;
        }
        const { attributes } = this.#machine.snapshot.context.target;
        const fields = {
            link: () => this.#renderField('address', 'address', attributes['href']),
            image: () =>
                html`${this.#renderField('address', 'address', attributes['src'])}
                    ${this.#renderField('description', 'description', attributes['alt'])}
                    <p id="help">${this.#text('description.help')}</p>
                    ${this.#renderField('width', 'width', attributes['width'], 'number')}
                    ${this.#renderField('height', 'height', attributes['height'], 'number')}`,
            caption: () => this.#renderField('caption', 'caption', attributes['caption']),
        }[dialog]();
        return this.#renderPanel(dialog, fields);
    }

    #renderPanel(dialog: DialogName, fields: TemplateResult): TemplateResult {
        const { refusal } = this.#machine.snapshot.context;
        return html`<form
            class="panel"
            part="dialog"
            data-dialog=${dialog}
            aria-label=${this.#text(dialog)}
            novalidate
            @keydown=${this.#dialogKeydown}
            @submit=${(event: SubmitEvent) => {
                event.preventDefault();
                if (event.currentTarget instanceof HTMLFormElement) {
                    this.#apply(event.currentTarget, true);
                }
            }}
        >
            ${fields}
            ${
                refusal === undefined
                    ? nothing
                    : html`<p id="refusal" class="alert theme-danger" role="alert">
                          ${this.#text(`refuse.${refusal}`)}
                      </p>`
            }
            <div class="actions">
                <button type="submit" class="btn-solid theme-primary btn-sm">
                    ${this.#text('apply')}
                </button>
                <button
                    type="button"
                    class="btn-outline theme-secondary btn-sm cancel"
                    @click=${() => {
                        this.#machine.send({ type: 'dialog.close', focus: true });
                    }}
                >
                    ${this.#text('cancel')}
                </button>
            </div>
        </form>`;
    }

    #renderField(
        name: string,
        message: string,
        value: DialogValues[string],
        type = 'text',
    ): TemplateResult {
        const { refusal } = this.#machine.snapshot.context;
        const refused =
            (name === 'address' && refusal !== undefined && refusal !== 'image-description') ||
            (name === 'description' && refusal === 'image-description');
        const describedBy = [
            ...(name === 'description' ? ['help'] : []),
            ...(refused ? ['refusal'] : []),
        ].join(' ');
        return html`<label class="form-label" for=${name}>${this.#text(message)}</label>
            <input
                class="form-control"
                id=${name}
                name=${name}
                type=${type}
                dir=${name === 'address' ? 'ltr' : nothing}
                min=${type === 'number' ? 1 : nothing}
                autocomplete="off"
                aria-invalid=${refused ? 'true' : nothing}
                aria-describedby=${describedBy || nothing}
                .defaultValue=${String(value ?? '')}
            />`;
    }

    #renderNotice(): TemplateResult {
        const snapshot = this.#machine.snapshot;
        const { lost, sourceFailed } = snapshot.context;
        const loses = !snapshot.matches({ notice: 'none' });
        const open = snapshot.matches({ notice: 'list' });
        return html`${
                sourceFailed
                    ? html`<div class="panel alert theme-danger failure" role="alert">
                          <p>${this.#text('source.fail')}</p>
                      </div>`
                    : nothing
            }
            <div
                class=${loses ? 'panel alert theme-warning' : nothing}
                part=${loses ? 'notice' : nothing}
            >
                <div role="status">${loses ? html`<p>${this.#text('notice')}</p>` : nothing}</div>
                ${loses ? this.#renderLost(lost, open) : nothing}
            </div>`;
    }

    #renderLost(lost: readonly LostPart[], open: boolean): TemplateResult {
        return html`<div class="actions">
                <button
                    type="button"
                    class="btn-outline theme-secondary btn-sm lost-toggle"
                    aria-expanded=${open ? 'true' : 'false'}
                    @click=${() => {
                        this.#machine.send({ type: 'notice.toggle' });
                    }}
                >
                    ${this.#text(open ? 'notice.hide' : 'notice.show')}
                </button>
            </div>
            ${
                open
                    ? html`<ul class="lost">
                              ${lost.map((part) => html`<li>${this.#describe(part)}</li>`)}
                          </ul>
                          <p id="result-label">${this.#text('result')}</p>
                          <pre
                              class="result"
                              dir="ltr"
                              tabindex="0"
                              role="region"
                              aria-labelledby="result-label"
                          >
${formatSource(cleanContent(this.value))}</pre>`
                    : nothing
            }`;
    }

    #describe({ kind, name, on = '', count }: LostPart): string {
        switch (kind) {
            case 'element':
                return this.#text('lost.element', name, count);
            case 'attribute':
                return this.#text('lost.attribute', name, on, count);
            case 'text':
                return this.#text('lost.text', name);
            default:
                return this.#text('lost.nesting');
        }
    }
}

if (!customElements.get('up-html-editor')) {
    customElements.define('up-html-editor', UpHtmlEditor);
}

declare global {
    interface HTMLElementTagNameMap {
        'up-html-editor': UpHtmlEditor;
    }
}
