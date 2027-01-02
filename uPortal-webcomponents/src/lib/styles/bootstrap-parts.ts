import postcss, { AtRule, type Container, type Document, type Node } from 'postcss';

/**
 * The parts of Bootstrap that the web components use. A name stands for the class and for each
 * class that starts with it and a hyphen: `btn` is also `btn-solid`. Add a part only when a
 * component needs it: the stylesheet is shared, but every byte is parsed.
 */
export const componentParts = [
    // States of the parts below
    'active',
    'disabled',
    'alert',
    'btn',
    'dialog',
    'form-control',
    'form-field',
    'form-label',
    'input-group',
    'list-group',
    'nav',
    'page',
    'pagination',
    'radio',
    'spinner',
    'table',
    'theme',
    'visually-hidden',
];

/** The parts that the admin pages (up-admin-pages.css) use. */
export const adminPageParts = [...componentParts, 'breadcrumb', 'check', 'list'];

/** The classes that a selector asks for, without those in `:not(…)` and `:has(…)`. */
export function classesOf(selector: string): string[] {
    let rest = selector;
    for (let start = rest.search(/:(not|has)\(/); start !== -1;) {
        let end = rest.indexOf('(', start) + 1;
        for (let depth = 1; depth > 0; end++) {
            depth += rest[end] === '(' ? 1 : 0;
            depth -= rest[end] === ')' ? 1 : 0;
        }
        rest = rest.slice(0, start) + rest.slice(end);
        start = rest.search(/:(not|has)\(/);
    }
    return Array.from(rest.matchAll(/\.((?:\\.|[\w-])+)/g), ([, name = '']) => name);
}

function isKeyframes(node: Container | undefined): boolean {
    return node instanceof AtRule && node.name.endsWith('keyframes');
}

/** The name of the cascade layer that a node is in, or `undefined`. */
function layerOf(node: Container | Document | undefined): string | undefined {
    for (let parent = node; parent; parent = parent.parent) {
        if (parent instanceof AtRule && parent.name === 'layer') {
            return parent.params;
        }
    }
    return undefined;
}

/** Removes a node, and the blocks around it that it leaves empty. */
function removeWithEmptyParents(node: Node): void {
    const { parent } = node;
    node.remove();
    if (parent instanceof AtRule && parent.nodes?.length === 0) {
        removeWithEmptyParents(parent);
    }
}

/**
 * The rules of Bootstrap's compiled stylesheet for the given parts: its variables, its rules for
 * plain elements, and each selector whose classes are all of these parts. There are no rules for
 * the layout of a page and no utilities. The cascade layers and their order stay.
 */
export function pickParts(bootstrapCss: string, parts: readonly string[]): string {
    const root = postcss.parse(bootstrapCss);
    const isPart = (name: string) =>
        parts.some((part) => name === part || name.startsWith(`${part}-`));

    root.walkRules((rule) => {
        const layer = layerOf(rule.parent);
        if (layer === 'reboot' || isKeyframes(rule.parent) || rule.parent?.type === 'rule') {
            return;
        }
        const selectors = rule.selectors.filter((selector) => {
            const classes = classesOf(selector);
            return classes.length === 0
                ? layer === undefined
                : layer !== 'layout' && layer !== 'utilities' && classes.every(isPart);
        });
        if (selectors.length === 0) {
            removeWithEmptyParents(rule);
        } else {
            rule.selectors = selectors;
        }
    });

    const animations: string[] = [];
    root.walkDecls(/^(--bs-.*)?animation(-name)?$/, ({ value }) => void animations.push(value));
    root.walkAtRules(/keyframes$/, (keyframes) => {
        if (!animations.some((value) => value.split(/[\s,]+/).includes(keyframes.params))) {
            removeWithEmptyParents(keyframes);
        }
    });
    // Only the first line of a file may have it
    root.walkAtRules('charset', (charset) => void charset.remove());
    root.walkComments((comment) => {
        if (!comment.text.startsWith('!')) {
            comment.remove();
        }
    });
    return `${root.toString()}\n`;
}
