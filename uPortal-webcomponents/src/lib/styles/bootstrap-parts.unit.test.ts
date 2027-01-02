import { readFileSync } from 'node:fs';
import postcss from 'postcss';
import { describe, expect, it } from 'vite-plus/test';
import { adminPageParts, classesOf, componentParts, pickParts } from './bootstrap-parts';

const bootstrapCss = readFileSync(
    new URL('../../../node_modules/bootstrap/dist/css/bootstrap.css', import.meta.url),
    'utf8',
);

const pick = (css: string, ...parts: string[]) =>
    pickParts(css, parts).replaceAll(/\s+/g, ' ').trim();

describe('pickParts', () => {
    it('keeps the variables, the order of the layers and the rules for plain elements', () => {
        const css =
            ':root, :host { --bs-a: 1; } @layer reboot, forms; @layer reboot { h1, .h1 { margin: 0; } }';
        expect(pick(css)).toBe(css);
    });

    it('keeps the selectors of a part and of the classes that start with its name', () => {
        expect(
            pick(
                '@layer components { .btn, .btn-solid, .btnx, .card .btn { gap: 0; } .card { gap: 0; } }',
                'btn',
            ),
        ).toBe('@layer components { .btn, .btn-solid { gap: 0; } }');
    });

    it('does not ask for the classes in :not() and :has()', () => {
        const css =
            '@layer forms { .field:not(.a, :has(.b)):has(> .check) label, .x .field { gap: 0; } }';
        expect(pick(css, 'field')).toBe(
            '@layer forms { .field:not(.a, :has(.b)):has(> .check) label { gap: 0; } }',
        );
    });

    it('leaves out the layout of a page, utilities and rules for the markup of scripts', () => {
        expect(
            pick(
                '@layer layout { .a { gap: 0; } } @layer utilities { .a { gap: 0; } }' +
                    '@layer components { @media (width > 1px) { [data-vc] { gap: 0; } } }',
                'a',
            ),
        ).toBe('');
    });

    it('leaves out the variants for a width', () => {
        expect(pick(String.raw`@layer content { .md\:table, .table { gap: 0; } }`, 'table')).toBe(
            '@layer content { .table { gap: 0; } }',
        );
    });

    it('looks into :is() and :where(), and keeps nested rules', () => {
        expect(
            pick(
                '@layer forms { :where(.a) b { gap: 0; } :is(.a, .c) { gap: 0; } .a { &:hover { gap: 0; } } }',
                'a',
            ),
        ).toBe('@layer forms { :where(.a) b { gap: 0; } .a { &:hover { gap: 0; } } }');
    });

    it('keeps the animations that its rules use', () => {
        const spin = '@keyframes spin { to { rotate: 1turn; } }';
        const rule = '@layer components { .a { animation: 1s ease spin, 2s other; } }';
        expect(pick(`${rule} ${spin} @keyframes blink { 50% { opacity: 0; } }`, 'a')).toBe(
            `${rule} ${spin}`,
        );
    });

    it('keeps the license and drops other comments and the charset', () => {
        expect(pick('@charset "UTF-8"; /*! MIT */ /* note */ a { color: red; }')).toBe(
            '/*! MIT */ a { color: red; }',
        );
    });
});

function classesIn(css: string): Set<string> {
    const classes = new Set<string>();
    postcss.parse(css).walkRules((rule) => {
        for (const name of rule.selectors.flatMap(classesOf)) {
            classes.add(name);
        }
    });
    return classes;
}

describe('the parts', () => {
    const ofBootstrap = classesIn(bootstrapCss);
    const ofComponents = classesIn(pickParts(bootstrapCss, componentParts));
    // form-text has all its rules in up-admin-pages.css
    const ofAdminPages = classesIn(pickParts(bootstrapCss, adminPageParts)).add('form-text');

    it('each have rules in Bootstrap', () => {
        const without = adminPageParts.filter(
            (part) =>
                ![...ofBootstrap].some((name) => name === part || name.startsWith(`${part}-`)),
        );
        expect(without).toEqual([]);
    });

    it.each(
        Object.entries(
            import.meta.glob<string>(
                ['../../components/**/*.ts', '!../../components/**/*.test.ts'],
                {
                    query: '?raw',
                    import: 'default',
                    eager: true,
                },
            ),
        ),
    )('have the classes of %s', (_path, source) => {
        expect(missing(source, ofComponents)).toEqual([]);
    });

    it.each(
        Object.entries(
            import.meta.glob<string>(
                '../../../../uPortal-admin-pages/src/main/resources/**/*.html',
                { query: '?raw', import: 'default', eager: true },
            ),
        ),
    )('have the classes of the admin page %s', (_path, source) => {
        expect(missing(source, ofAdminPages)).toEqual([]);
    });

    /** The classes of Bootstrap in `class` attributes of a template that `picked` doesn't have. */
    function missing(source: string, picked: Set<string>): string[] {
        const attributes = source.matchAll(/class(?:append)?=(?:"[^"]*"|'[^']*'|\$\{[^}]*\})/g);
        return Array.from(attributes, ([attribute]) => attribute.split(/[^\w-]+/))
            .flat()
            .filter((name) => ofBootstrap.has(name) && !picked.has(name));
    }
});
