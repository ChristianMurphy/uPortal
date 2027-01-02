import { fromPromise, type NonReducibleUnknown, type PromiseActorLogic } from 'xstate';

/**
 * An actor for a request that changes something and must not be sent twice.
 *
 * When an element moves in the page, its actor stops and is restored, and a `fromPromise` actor
 * then starts again. This one goes on with the request that is already on its way, and its outcome
 * reaches the restored machine. It has no abort signal, because a request that was sent can't be
 * taken back.
 *
 * It recognizes the request by its input, so the `input` of the `invoke` must be a function that
 * returns an object. Once the answer is there, the same object sends a new request.
 */
export function fromWrite<TOutput, TInput extends NonReducibleUnknown & object>(
    write: (input: TInput) => Promise<TOutput>,
): PromiseActorLogic<TOutput, TInput> {
    const sent = new WeakMap<TInput, Promise<TOutput>>();
    return fromPromise<TOutput, TInput>(({ input, signal }) => {
        const request = sent.get(input) ?? write(input);
        sent.set(input, request);
        const settled = (): void => {
            // An actor that was stopped meanwhile has not had the answer
            if (!signal.aborted) {
                sent.delete(input);
            }
        };
        request.then(settled, settled);
        return request;
    });
}
