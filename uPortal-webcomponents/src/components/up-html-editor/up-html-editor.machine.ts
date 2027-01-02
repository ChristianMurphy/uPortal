/**
 * The states of `<up-html-editor>`, as an XState machine (MOD-D31).
 *
 * A pure module: no DOM. Three actors work with the page, and the element provides them: `text`
 * (Tiptap, text-editor.ts), `source` (CodeMirror, source-editor.ts) and `page` (the form around the
 * element). The two editors keep the document, the selection and the undo history to themselves.
 * The machine gives them commands and knows what they said last: the HTML, what the toolbar shows,
 * and what a dialog changes.
 *
 * ```
 * editing
 *   writing          the formatted text and its toolbar
 *   dialog           the same with a dialog
 *     link           for a link's address
 *     image          for an image
 *     caption        for a table's caption
 *   source           the HTML; the toolbar only leads back
 *     loading        its module is on the way; a failure leads back to writing
 *     shown
 * notice
 *   none             a save loses nothing
 *   short            a save loses something: a sentence and a button for the list
 *   list             the same with the list and the HTML that a save writes
 * ```
 *
 * When the element moves in the page, the actors stop and start again. Each says that it started,
 * and gets its content then, because an actor that starts again has the input of its first start.
 */
import {
    assign,
    emit,
    enqueueActions,
    fromCallback,
    fromPromise,
    raise,
    sendTo,
    setup,
    stateIn,
} from 'xstate';
import { mergeLost, type LostPart } from './content-check';
import { loadSourceView } from './load-source-view';
import type * as SourceViewModule from './source-view';

export type DialogName = 'link' | 'image' | 'caption';

/** Why a dialog refuses its values. */
export type Refusal = 'link-address' | 'image-address' | 'image-description';

export type DialogValues = Readonly<Record<string, string | number | null | undefined>>;

/** A button of the toolbar, as it is at the selection. */
export interface ToolState {
    readonly name: string;
    readonly message: string;
    readonly argument: number | undefined;
    readonly glyph: string;
    readonly mirrored: boolean;
    /** Undefined for a button that isn't a toggle. */
    readonly pressed: boolean | undefined;
    readonly enabled: boolean;
}

/** The text, its selection and what an open dialog changes, as JSON. */
export interface SavedText {
    readonly doc: unknown;
    readonly selection: unknown;
    readonly target:
        | {
              readonly selection: unknown;
              readonly empty: boolean;
              readonly table: number | undefined;
              readonly attributes: DialogValues;
          }
        | undefined;
}

export type TextCommand =
    | { type: 'open'; value: string; saved: SavedText | undefined }
    /** Shows what was typed in the HTML view. */
    | { type: 'replace'; value: string }
    | { type: 'use'; name: string }
    | { type: 'apply'; dialog: DialogName; fields: Readonly<Record<string, string>> }
    /** The dialog is closed, so nothing has to be kept for it. */
    | { type: 'drop' }
    | { type: 'save' }
    | { type: 'focus' };

export type SourceCommand = { type: 'open'; value: string } | { type: 'focus' };

export interface SourceInput {
    readonly module: typeof SourceViewModule | undefined;
}

export interface HtmlEditorContext {
    /** The content's HTML as the form would send it; undefined until the element has read it. */
    value: string | undefined;
    /** What a save loses of the stored content, whatever is edited meanwhile. */
    stored: readonly LostPart[];
    /** What a save loses of the stored content, and of the HTML that is being typed. */
    lost: readonly LostPart[];
    saved: SavedText | undefined;
    /** The groups of the toolbar; empty until the text is there. */
    tools: readonly (readonly ToolState[])[];
    /** The position of the button that Tab goes to. */
    tool: number;
    /** The open dialog; another number each time, so that its fields start afresh. */
    target: { readonly id: number; readonly attributes: DialogValues };
    refusal: Refusal | undefined;
    /** The HTML view couldn't be loaded. */
    sourceFailed: boolean;
    sourceView: typeof SourceViewModule | undefined;
}

export type HtmlEditorEvent =
    /** From the element: it has read its text box, or another one. */
    | { type: 'content.opened'; value: string; lost: readonly LostPart[] }
    /** The element leaves the page, perhaps for another place in it. */
    | { type: 'element.leaves' }
    | { type: 'tool.used'; name: string; position: number }
    | { type: 'tool.focused'; position: number }
    /** From a dialog, or the toolbar: back to the text or the HTML. */
    | { type: 'focus.back' }
    /** `focus` unless the page's form sends the dialog. */
    | {
          type: 'dialog.apply';
          dialog: DialogName;
          fields: Readonly<Record<string, string>>;
          focus: boolean;
      }
    | { type: 'dialog.open'; dialog: DialogName; attributes?: DialogValues }
    | { type: 'dialog.refuse'; refusal: Refusal; focus?: boolean }
    | { type: 'dialog.close'; focus?: boolean }
    | { type: 'source.show' }
    | { type: 'source.hide' }
    /** Content was opened, or typed in the source view. */
    | { type: 'content.checked'; lost: readonly LostPart[] }
    | { type: 'notice.toggle' }
    /** From an editor: someone changed the content; `lost` with HTML that was typed. */
    | { type: 'content.changed'; html: string; lost?: readonly LostPart[] }
    | { type: 'text.started' }
    | { type: 'text.shown'; tools: readonly (readonly ToolState[])[] }
    | { type: 'text.saved'; saved: SavedText }
    | { type: 'source.started' }
    | { type: 'source.failed' };

export type FocusTarget = 'dialog' | 'refused' | 'tool' | 'source-tool' | 'editor' | 'source';

export type HtmlEditorEmitted =
    | { type: 'content.changed'; html: string }
    | { type: 'focus.requested'; target: FocusTarget };

/** The action that gives the text a command. */
const toText = (command: TextCommand) => ({ type: 'tellText', params: { command } }) as const;

export const htmlEditorMachine = setup({
    // oxlint-disable-next-line typescript/no-unnecessary-type-assertion, typescript/no-unsafe-type-assertion -- XState reads the machine's types from it
    types: {} as {
        context: HtmlEditorContext;
        events: HtmlEditorEvent;
        emitted: HtmlEditorEmitted;
    },
    actors: {
        loadSourceView: fromPromise(() => loadSourceView()),
        text: fromCallback<TextCommand, undefined, HtmlEditorEvent>(() => {}),
        source: fromCallback<SourceCommand, SourceInput, HtmlEditorEvent>(() => {}),
        page: fromCallback<HtmlEditorEvent, undefined, HtmlEditorEvent>(() => {}),
    },
    guards: {
        opens: (_, params: { opened: DialogName; dialog: DialogName }) =>
            params.opened === params.dialog,
        losesNothing: (_, { lost }: { lost: readonly LostPart[] }) => lost.length === 0,
        isOpened: ({ context }) => context.value !== undefined,
    },
    actions: {
        check: assign((_, { lost }: { lost: readonly LostPart[] }) => ({ lost })),
        accept: assign({ refusal: undefined, sourceFailed: false }),
        refuse: assign((_, { refusal }: { refusal: Refusal }) => ({ refusal })),
        fail: assign({ sourceFailed: true }),
        /** Puts the HTML into the text box, before the page hears of it; the element provides it. */
        write: (_args, _params: { html: string }) => {},
        moveFocus: emit((_, { target }: { target: FocusTarget }) => ({
            type: 'focus.requested' as const,
            target,
        })),
        tellText: sendTo('text', (_, { command }: { command: TextCommand }) => command),
        openText: sendTo('text', ({ context }) => ({
            type: 'open' as const,
            value: context.value ?? '',
            saved: context.saved,
        })),
        /** Takes content that the element has read, and shows it. */
        read: enqueueActions(
            ({ enqueue }, { value, lost }: { value: string; lost: readonly LostPart[] }) => {
                enqueue.assign({ value, stored: lost, saved: undefined });
                enqueue.sendTo('text', { type: 'open', value, saved: undefined });
                enqueue.raise({ type: 'content.checked', lost });
            },
        ),
        openDialog: enqueueActions(({ context, enqueue }, params: { attributes: DialogValues }) => {
            enqueue.assign({ target: { id: context.target.id + 1, ...params } });
            enqueue.emit({ type: 'focus.requested', target: 'dialog' });
        }),
    },
}).createMachine({
    id: 'htmlEditor',
    type: 'parallel',
    context: {
        value: undefined,
        stored: [],
        lost: [],
        saved: undefined,
        tools: [],
        tool: 0,
        target: { id: 0, attributes: {} },
        refusal: undefined,
        sourceFailed: false,
        sourceView: undefined,
    },
    invoke: [
        { id: 'text', src: 'text' },
        { id: 'page', src: 'page' },
    ],
    on: {
        'content.changed': {
            actions: [
                // What was saved for an earlier move is out of date
                assign({ value: ({ event }) => event.html, saved: undefined }),
                { type: 'write', params: ({ event }) => ({ html: event.html }) },
                emit(({ event }) => ({ type: 'content.changed' as const, html: event.html })),
                enqueueActions(({ context, event, enqueue }) => {
                    if (event.lost !== undefined) {
                        const lost = mergeLost([...context.stored, ...event.lost]);
                        enqueue.raise({ type: 'content.checked', lost });
                    }
                }),
            ],
        },
        'text.started': { guard: 'isOpened', actions: 'openText' },
        'text.shown': {
            actions: assign(({ context, event: { tools } }) => ({
                tools,
                // The last button is the one for the HTML
                tool: Math.min(context.tool, tools.flat().length),
            })),
        },
        'text.saved': { actions: assign({ saved: ({ event }) => event.saved }) },
        'element.leaves': { actions: toText({ type: 'save' }) },
        'tool.focused': {
            actions: [
                assign({ tool: ({ event }) => event.position }),
                { type: 'moveFocus', params: { target: 'tool' } },
            ],
        },
        'tool.used': {
            actions: [
                assign({ tool: ({ event }) => event.position }),
                sendTo('text', ({ event }) => ({ type: 'use' as const, name: event.name })),
            ],
        },
    },
    states: {
        editing: {
            initial: 'writing',
            on: {
                'content.opened': {
                    target: '.writing',
                    actions: ['accept', { type: 'read', params: ({ event }) => event }],
                },
                'focus.back': { actions: toText({ type: 'focus' }) },
                'dialog.open': [
                    {
                        guard: {
                            type: 'opens',
                            params: ({ event }) => ({ opened: event.dialog, dialog: 'link' }),
                        },
                        target: '.dialog.link',
                        actions: [
                            'accept',
                            {
                                type: 'openDialog',
                                params: ({ event }) => ({ attributes: event.attributes ?? {} }),
                            },
                        ],
                    },
                    {
                        guard: {
                            type: 'opens',
                            params: ({ event }) => ({ opened: event.dialog, dialog: 'image' }),
                        },
                        target: '.dialog.image',
                        actions: [
                            'accept',
                            {
                                type: 'openDialog',
                                params: ({ event }) => ({ attributes: event.attributes ?? {} }),
                            },
                        ],
                    },
                    {
                        target: '.dialog.caption',
                        actions: [
                            'accept',
                            {
                                type: 'openDialog',
                                params: ({ event }) => ({ attributes: event.attributes ?? {} }),
                            },
                        ],
                    },
                ],
                'source.show': {
                    target: '.source',
                    actions: ['accept', assign({ tool: 0 }), toText({ type: 'drop' })],
                },
            },
            states: {
                writing: {},
                dialog: {
                    initial: 'link',
                    on: {
                        'dialog.apply': {
                            actions: [
                                sendTo('text', ({ event: { dialog, fields } }) => ({
                                    type: 'apply' as const,
                                    dialog,
                                    fields,
                                })),
                                raise(({ event: { focus } }) => ({ type: 'dialog.close', focus })),
                            ],
                        },
                        'dialog.refuse': {
                            actions: [
                                {
                                    type: 'refuse',
                                    params: ({ event }) => ({ refusal: event.refusal }),
                                },
                                enqueueActions(({ event, enqueue }) => {
                                    if (event.focus === true) {
                                        enqueue.emit({
                                            type: 'focus.requested',
                                            target: 'refused',
                                        });
                                    }
                                }),
                            ],
                        },
                        'dialog.close': {
                            target: 'writing',
                            actions: [
                                'accept',
                                toText({ type: 'drop' }),
                                enqueueActions(({ event, enqueue }) => {
                                    if (event.focus === true) {
                                        enqueue.sendTo('text', { type: 'focus' });
                                    }
                                }),
                            ],
                        },
                    },
                    states: { link: {}, image: {}, caption: {} },
                },
                source: {
                    initial: 'loading',
                    on: {
                        // The buttons for these are not there
                        'dialog.open': {},
                        'source.show': {},
                        'source.hide': {
                            target: 'writing',
                            actions: [
                                sendTo('text', ({ context }) => ({
                                    type: 'replace' as const,
                                    value: context.value ?? '',
                                })),
                                enqueueActions(({ context, enqueue }) => {
                                    if (context.value !== undefined) {
                                        enqueue.raise({
                                            type: 'content.checked',
                                            lost: context.stored,
                                        });
                                    }
                                }),
                                { type: 'moveFocus', params: { target: 'editor' } },
                            ],
                        },
                    },
                    states: {
                        loading: {
                            on: {
                                // The view that comes shows what is there then
                                'content.opened': {
                                    actions: [{ type: 'read', params: ({ event }) => event }],
                                },
                            },
                            invoke: {
                                id: 'loadSourceView',
                                src: 'loadSourceView',
                                onDone: {
                                    target: 'shown',
                                    actions: assign({ sourceView: ({ event }) => event.output }),
                                },
                                onError: {
                                    target: '#htmlEditor.editing.writing',
                                    actions: [
                                        'fail',
                                        { type: 'moveFocus', params: { target: 'source-tool' } },
                                    ],
                                },
                            },
                        },
                        shown: {
                            invoke: {
                                id: 'source',
                                src: 'source',
                                input: ({ context }) => ({ module: context.sourceView }),
                            },
                            on: {
                                'content.opened': {
                                    target: 'shown',
                                    reenter: true,
                                    actions: [{ type: 'read', params: ({ event }) => event }],
                                },
                                'source.started': {
                                    actions: [
                                        sendTo('source', ({ context }) => ({
                                            type: 'open' as const,
                                            value: context.value ?? '',
                                        })),
                                        { type: 'moveFocus', params: { target: 'source' } },
                                    ],
                                },
                                'source.failed': {
                                    target: '#htmlEditor.editing.writing',
                                    actions: [
                                        'fail',
                                        { type: 'moveFocus', params: { target: 'source-tool' } },
                                    ],
                                },
                                'focus.back': {
                                    actions: sendTo('source', { type: 'focus' as const }),
                                },
                            },
                        },
                    },
                },
            },
        },
        notice: {
            initial: 'none',
            on: {
                'content.checked': [
                    {
                        guard: {
                            type: 'losesNothing',
                            params: ({ event }) => ({ lost: event.lost }),
                        },
                        target: '.none',
                        actions: { type: 'check', params: ({ event }) => ({ lost: event.lost }) },
                    },
                    {
                        // Typing in the source view keeps an open list open
                        guard: stateIn({ notice: 'list' }),
                        actions: { type: 'check', params: ({ event }) => ({ lost: event.lost }) },
                    },
                    {
                        target: '.short',
                        actions: { type: 'check', params: ({ event }) => ({ lost: event.lost }) },
                    },
                ],
            },
            states: {
                none: {},
                short: { on: { 'notice.toggle': 'list' } },
                list: { on: { 'notice.toggle': 'short' } },
            },
        },
    },
});

export type HtmlEditorMachine = typeof htmlEditorMachine;
