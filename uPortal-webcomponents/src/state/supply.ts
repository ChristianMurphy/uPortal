import type { AnyStateMachine } from 'xstate';
import { logError } from './log-error';

type Supplied<TMachine extends AnyStateMachine> = NonNullable<
    NonNullable<Parameters<TMachine['provide']>[0]>['actions']
>;

/**
 * The machine with what it does in the page: functions for actions that do nothing in the machine
 * itself. They run at once, before the next render.
 *
 * An error in an action would stop the actor for good. So an error in one of these functions is
 * logged, and the machine goes on. A machine that has to know whether something failed needs an
 * actor with `onError` instead.
 */
export function supply<TMachine extends AnyStateMachine>(
    machine: TMachine,
    actions: Supplied<TMachine>,
): TMachine {
    const safe = Object.fromEntries(
        Object.entries(actions).map(([name, action]) => [
            name,
            (...given: unknown[]): void => {
                try {
                    // The types of provide() have checked the function against the machine
                    // oxlint-disable-next-line typescript/no-unsafe-type-assertion
                    (action as (...args: unknown[]) => void)(...given);
                } catch (error) {
                    logError(`The action ${name} failed.`, error);
                }
            },
        ]),
    );
    // oxlint-disable-next-line typescript/no-unsafe-type-assertion -- The same machine
    return machine.provide({ actions: safe }) as TMachine;
}
