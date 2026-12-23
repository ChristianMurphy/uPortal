/*
 * Modern replacement for Fluid LayoutPreferencesPersistence
 * Handles layout state persistence via AJAX
 */
'use strict';

class ModernLayoutPreferencesPersistence {
    constructor(container, options = {}) {
        this.container =
            typeof container === 'string'
                ? document.querySelector(container)
                : container;
        this.options = {
            saveLayoutUrl: '/uPortal/api/layout',
            // Off for a caller that tells the user about the failure itself
            showErrors: true,
            ...options,
            messages: {
                ...ModernLayoutPreferencesPersistence.messages,
                ...options.messages,
            },
        };

        this.events = {
            onSuccess: [],
            onError: [],
        };
    }

    /**
     * Update layout preferences via AJAX
     * @param {Object} data - Layout data to persist
     * @param {Function} success - Success callback
     */
    async update(data, success) {
        try {
            // Handle array parameters properly for server
            const formData = new URLSearchParams();
            for (const key of Object.keys(data)) {
                if (Array.isArray(data[key])) {
                    // Convert arrays to multiple parameters with [] suffix
                    for (const value of data[key]) {
                        formData.append(key + '[]', value);
                    }
                } else {
                    formData.append(key, data[key]);
                }
            }

            const response = await fetch(this.options.saveLayoutUrl, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    ...window.up.csrfHeaders(),
                },
                body: formData,
            });

            if (response.ok) {
                let result = null;

                // Try to parse JSON, but don't fail if it's not JSON
                try {
                    const text = await response.text();
                    result = text.trim() ? JSON.parse(text) : {success: true};
                } catch {
                    // Server returned non-JSON response, which is OK for some operations
                    result = {success: true};
                }

                // Fire success events
                this.fireEvent('onSuccess', result);

                // Call success callback if provided
                if (success) {
                    success(result);
                }

                return result;
            } else {
                const errorText = await response.text();
                console.error('Server error response:', errorText);
                throw new Error(
                    `HTTP ${response.status}: ${response.statusText}\n${errorText}`
                );
            }
        } catch (error) {
            console.error('Layout persistence error:', error);

            // Fire error events
            this.fireEvent('onError', this, null, error.message, error);

            if (this.options.showErrors) {
                this.showErrorMessage();
            }

            throw error;
        }
    }

    /**
     * Fire event to registered listeners
     * @param {string} eventName - Name of event to fire
     * @param {...any} args - Arguments to pass to listeners
     */
    fireEvent(eventName, ...arguments_) {
        if (this.events[eventName]) {
            for (const listener of this.events[eventName]) {
                if (typeof listener === 'function') {
                    listener(...arguments_);
                }
            }
        }
    }

    /**
     * Add event listener
     * @param {string} eventName - Name of event
     * @param {Function} listener - Listener function
     */
    addEventListener(eventName, listener) {
        if (!this.events[eventName]) {
            this.events[eventName] = [];
        }
        this.events[eventName].push(listener);
    }

    /**
     * Tell the user that the change wasn't saved. The page still shows the change, so the message
     * stays until the user closes it. A screen reader reads it out (role="alert").
     */
    showErrorMessage() {
        document.querySelector('.layout-persistence-error-message')?.remove();

        const alert = document.createElement('div');
        alert.className =
            'layout-persistence-error-message alert alert-danger';
        alert.setAttribute('role', 'alert');
        Object.assign(alert.style, {
            position: 'fixed',
            top: '20px',
            insetInlineStart: '20px',
            insetInlineEnd: '20px',
            maxWidth: '600px',
            marginInline: 'auto',
            zIndex: '9999',
            display: 'flex',
            alignItems: 'flex-start',
            gap: '12px',
        });
        const text = document.createElement('span');
        text.style.flexGrow = '1';
        const close = document.createElement('button');
        close.type = 'button';
        close.className = 'btn-close';
        close.setAttribute('aria-label', this.options.messages.close);
        close.addEventListener('click', () => alert.remove());
        alert.append(text, close);
        document.body.append(alert);
        // Screen readers announce a change inside an alert that is already on the page
        text.textContent = this.options.messages.error;
    }
}

/**
 * The messages for every instance. LayoutPreferences puts the ones in the user's language here,
 * since most callers don't pass any.
 */
ModernLayoutPreferencesPersistence.messages = {
    error: "Your change to the page wasn't saved. Reload the page to see your saved layout.",
    close: 'Close',
};

// Make class available globally for modern-layout-preferences.js to use
window.ModernLayoutPreferencesPersistence = ModernLayoutPreferencesPersistence;
