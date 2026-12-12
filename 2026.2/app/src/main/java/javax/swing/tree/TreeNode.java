package javax.swing.tree;

import java.util.Enumeration;

/**
 * Android has no javax.swing. FreeMarker's TemplateElement implements this interface, so loading any template
 * class fails with NoClassDefFoundError unless a class of this name exists. Only the declaration is needed:
 * the app never calls the Swing-based debug/tree features.
 */
public interface TreeNode {
    TreeNode getChildAt(int childIndex);
    int getChildCount();
    TreeNode getParent();
    int getIndex(TreeNode node);
    boolean getAllowsChildren();
    boolean isLeaf();
    Enumeration<? extends TreeNode> children();
}
