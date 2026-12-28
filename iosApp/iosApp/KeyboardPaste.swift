import UIKit

/// Compose text fields accept `paste:` only while their own edit menu is open, so the paste button of the
/// iPad keyboard does nothing. This makes a focused field accept it at any time.
enum KeyboardPaste {
    static func install() {
        guard let view = NSClassFromString("CMPEditMenuView") else { return }
        replaceCanPerformAction(in: view)
        replacePaste(in: view)
    }

    private static func menuShown(_ view: UIView) -> Bool {
        let getter = NSSelectorFromString("isEditMenuShown")
        guard view.responds(to: getter), let method = class_getInstanceMethod(type(of: view), getter) else { return true }
        typealias Getter = @convention(c) (AnyObject, Selector) -> Bool
        return unsafeBitCast(method_getImplementation(method), to: Getter.self)(view, getter)
    }

    private static func replaceCanPerformAction(in view: AnyClass) {
        let selector = #selector(UIResponder.canPerformAction(_:withSender:))
        guard let method = class_getInstanceMethod(view, selector) else { return }
        typealias Original = @convention(c) (AnyObject, Selector, Selector, Any?) -> Bool
        let original = unsafeBitCast(method_getImplementation(method), to: Original.self)
        let block: @convention(block) (UIView, Selector, Any?) -> Bool = { field, action, sender in
            if action == #selector(UIResponderStandardEditActions.paste(_:)), field.isFirstResponder,
               field is UITextInput, !menuShown(field) {
                return UIPasteboard.general.hasStrings
            }
            return original(field, selector, action, sender)
        }
        class_replaceMethod(view, selector, imp_implementationWithBlock(block), method_getTypeEncoding(method))
    }

    private static func replacePaste(in view: AnyClass) {
        let selector = #selector(UIResponderStandardEditActions.paste(_:))
        guard let method = class_getInstanceMethod(view, selector) else { return }
        typealias Original = @convention(c) (AnyObject, Selector, Any?) -> Void
        let original = unsafeBitCast(method_getImplementation(method), to: Original.self)
        let block: @convention(block) (UIView, Any?) -> Void = { field, sender in
            if !menuShown(field), let input = field as? UITextInput {
                if let text = UIPasteboard.general.string { input.insertText(text) }
            } else {
                original(field, selector, sender)
            }
        }
        class_replaceMethod(view, selector, imp_implementationWithBlock(block), method_getTypeEncoding(method))
    }
}
