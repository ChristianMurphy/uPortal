/**
 * The formatted text: Tiptap, as an actor of the element's machine.
 *
 * The actor makes the editor and destroys it, takes {@link TextCommand}s and answers with plain
 * data: the HTML, what the toolbar shows and what a dialog changes. The document, the selection and
 * the undo history stay the editor's own, because ProseMirror changes them within the browser's
 * events. What an open dialog changes is a place in that document, so it is here too.
 */
import { Editor, getMarkRange, type JSONContent } from '@tiptap/core';
import {
    AllSelection,
    NodeSelection,
    Selection,
    TextSelection,
    type EditorState,
    type SelectionBookmark,
    type Transaction,
} from '@tiptap/pm/state';
import { findTable } from '@tiptap/pm/tables';
import { fromCallback, type CallbackActorLogic } from 'xstate';
import { runSafely } from '../../state/log-error';
import { normalizeAddress } from './addresses';
import { contentExtensions, parseContent, positive, serializeContent } from './content-schema';
import { toolbarGroups } from './toolbar';
import type {
    DialogName,
    DialogValues,
    HtmlEditorEvent,
    SavedText,
    TextCommand,
    ToolState,
} from './up-html-editor.machine';

interface DialogTarget {
    readonly selection: SelectionBookmark;
    /** Nothing was selected, so that there is nothing to lose. */
    readonly empty: boolean;
    /** Where the table of a caption is. */
    readonly table: number | undefined;
    readonly attributes: DialogValues;
}

/** What a dialog changes: the whole link around the cursor, or what is selected. */
function targetSelection(editor: Editor, dialog: DialogName): Selection {
    const { doc, schema, selection } = editor.state;
    const link = schema.marks['link'];
    // A cursor beside a link is not in it, and gets a new one
    if (dialog === 'link' && selection.empty && link && editor.isActive('link')) {
        const range = getMarkRange(selection.$from, link);
        return range ? TextSelection.create(doc, range.from, range.to) : selection;
    }
    // Text that is added later isn't selected
    return selection instanceof AllSelection
        ? TextSelection.between(selection.$from, selection.$to)
        : selection;
}

/** The table around the selection, or the first one in it. */
function selectedTable({ doc, selection }: EditorState): number | undefined {
    let table = findTable(selection.$from)?.pos;
    doc.nodesBetween(selection.from, selection.to, (node, position) => {
        if (node.type.name === 'table') {
            table ??= position;
        }
    });
    return table;
}

function openTarget(editor: Editor, dialog: DialogName): DialogTarget {
    const { state } = editor;
    const { selection } = state;
    const target = targetSelection(editor, dialog);
    const table = dialog === 'caption' ? selectedTable(state) : undefined;
    const image =
        selection instanceof NodeSelection && selection.node.type.name === 'image'
            ? selection.node.attrs
            : {};
    const attributes = {
        link: () => editor.getAttributes('link'),
        // Nothing for an image that isn't there yet
        image: () => image,
        caption: () => (table === undefined ? {} : (state.doc.nodeAt(table)?.attrs ?? {})),
    }[dialog]();
    return { selection: target.getBookmark(), empty: target.empty, table, attributes };
}

/** Where the target is after the change, or nothing when it was deleted. */
function follow(
    target: DialogTarget,
    { mapping, before, doc }: Transaction,
): DialogTarget | undefined {
    if (mapping.maps.length === 0) {
        return target;
    }
    let selection = target.selection.map(mapping);
    const old = target.selection.resolve(before);
    if (old instanceof TextSelection && !old.empty) {
        // What is typed at its ends isn't a part of it
        const from = mapping.map(old.from, 1);
        const to = Math.max(from, mapping.map(old.to, -1));
        selection = TextSelection.create(doc, from, to).getBookmark();
    }
    const { table } = target;
    const deleted =
        table === undefined
            ? !target.empty && selection.resolve(doc).empty
            : mapping.mapResult(table + 1).deletedAcross;
    return deleted
        ? undefined
        : {
              ...target,
              selection,
              table: table === undefined ? undefined : mapping.map(table),
          };
}

/** What a dialog does with its values, which the element has checked. */
const APPLY: Record<
    DialogName,
    (editor: Editor, target: DialogTarget, field: (name: string) => string) => void
> = {
    link: (editor, target, field) => {
        select(editor, target);
        const href = normalizeAddress(field('address'));
        const link = { type: 'link', attrs: { href } };
        if (editor.state.selection.empty && !editor.isActive('link')) {
            editor.commands.insertContent({ type: 'text', text: href, marks: [link] });
        } else {
            editor.chain().extendMarkRange('link').setMark('link', { href }).run();
        }
    },
    image: (editor, target, field) => {
        select(editor, target);
        const attrs = {
            src: normalizeAddress(field('address')),
            alt: field('description').trim(),
            width: positive(field('width')),
            height: positive(field('height')),
        };
        if (target.attributes['src'] === undefined) {
            editor.commands.insertContent({ type: 'image', attrs });
        } else {
            editor.commands.updateAttributes('image', attrs);
        }
    },
    caption: ({ state, view }, { table }, field) => {
        if (table !== undefined) {
            view.dispatch(state.tr.setNodeAttribute(table, 'caption', field('caption').trim()));
        }
    },
};

/** Selects again what was selected when the dialog opened. */
function select({ state, view }: Editor, { selection }: DialogTarget): void {
    view.dispatch(state.tr.setSelection(selection.resolve(state.doc)));
}

function toolStates(editor: Editor): ToolState[][] {
    return toolbarGroups(editor).map((group) =>
        group.map(({ name, message, argument, glyph, mirrored, pressed, enabled }) => ({
            name,
            message,
            argument,
            glyph,
            mirrored: mirrored === true,
            pressed: pressed?.(editor),
            enabled: enabled?.(editor) !== false,
        })),
    );
}

/** The actor; `place` is where in the element the text goes. */
export function textEditor(
    place: () => HTMLElement,
): CallbackActorLogic<TextCommand, undefined, HtmlEditorEvent> {
    return fromCallback<TextCommand, undefined, HtmlEditorEvent>(({ receive, sendBack }) => {
        let editor: Editor | undefined;
        let target: DialogTarget | undefined;

        const open = (value: string, saved: SavedText | undefined): void => {
            // Another editor each time, so that undo doesn't bring back what is no longer there
            editor?.destroy();
            target = undefined;
            const opened = new Editor({
                element: place(),
                extensions: contentExtensions,
                // oxlint-disable-next-line typescript/no-unsafe-type-assertion -- its own JSON
                content: (saved?.doc as JSONContent | undefined) ?? parseContent(value).toJSON(),
                // The component's own styles hold what the editor needs; the page's head stays as it is
                injectCSS: false,
                editorProps: {
                    attributes: {
                        role: 'textbox',
                        'aria-multiline': 'true',
                        'aria-describedby': 'keys',
                    },
                },
                onTransaction: ({ editor: changed, transaction, appendedTransactions }) => {
                    for (const each of [transaction, ...appendedTransactions]) {
                        if (target !== undefined) {
                            target = follow(target, each);
                            if (target === undefined) {
                                sendBack({ type: 'dialog.close' });
                            }
                        }
                    }
                    sendBack({ type: 'text.shown', tools: toolStates(changed) });
                },
                onUpdate: ({ editor: { state } }) => {
                    sendBack({ type: 'content.changed', html: serializeContent(state.doc) });
                },
            });
            editor = opened;
            if (saved !== undefined) {
                const { state, view } = opened;
                const at = (json: unknown) => Selection.fromJSON(state.doc, json);
                view.dispatch(state.tr.setSelection(at(saved.selection)));
                target = saved.target && {
                    ...saved.target,
                    selection: at(saved.target.selection).getBookmark(),
                };
            }
            sendBack({ type: 'text.shown', tools: toolStates(opened) });
        };

        const run = (command: Exclude<TextCommand, { type: 'open' }>, current: Editor): void => {
            const { doc, selection } = current.state;
            switch (command.type) {
                case 'use': {
                    const button = toolbarGroups(current)
                        .flat()
                        .find(({ name }) => name === command.name);
                    if (button?.enabled?.(current) === false) {
                        return;
                    }
                    if (button?.dialog !== undefined) {
                        target = openTarget(current, button.dialog);
                        const { attributes } = target;
                        sendBack({ type: 'dialog.open', dialog: button.dialog, attributes });
                        return;
                    }
                    button?.run?.(current.chain().focus()).run();
                    return;
                }
                case 'apply':
                    if (target !== undefined) {
                        const { dialog, fields } = command;
                        APPLY[dialog](current, target, (name) => fields[name] ?? '');
                    }
                    return;
                case 'drop':
                    target = undefined;
                    return;
                case 'replace': {
                    const content = parseContent(command.value);
                    if (serializeContent(doc) !== serializeContent(content)) {
                        current.commands.setContent(content.toJSON(), { emitUpdate: false });
                    }
                    return;
                }
                case 'focus':
                    current.commands.focus();
                    return;
                default:
                    sendBack({
                        type: 'text.saved',
                        saved: {
                            doc: doc.toJSON() as unknown,
                            selection: selection.toJSON() as unknown,
                            target: target && {
                                ...target,
                                selection: target.selection.resolve(doc).toJSON() as unknown,
                            },
                        },
                    });
            }
        };

        receive((command) => {
            // An error would stop the machine, and what is typed after it would be lost
            runSafely('The HTML editor failed.', () => {
                if (command.type === 'open') {
                    open(command.value, command.saved);
                } else if (editor !== undefined) {
                    run(command, editor);
                }
            });
        });
        sendBack({ type: 'text.started' });
        return () => {
            editor?.destroy();
        };
    });
}
