import Foundation

/// The evaluation graph covers the whole displayed study line: every position from the first to the last gets a
/// fixed-budget AI score, in order. Same rules and budget as Android's GraphSweep.java.
/// The current position is left to the live analysis; positions that cannot be evaluated are skipped.
enum GraphSweep {
    /// The default match budget (Lv.8): 50,000 nodes with a 750ms cap per position, one candidate.
    static let nodes=50000,milliseconds=750
    struct Progress: Equatable {var done:Int,total:Int}
    /// A position is skipped by its ply and SFEN, so a repeated board elsewhere in the line is still scored.
    static func key(_ index:Int,_ sfen:String)->String {"\(index) \(sfen)"}
    /// First position of the line without a score, from the first ply; skips the cursor and positions that cannot be evaluated.
    static func next(positions:[String],scores:[Int:Evaluation],cursor:Int,skipped:Set<String>)->Int? {
        positions.indices.first{$0 != cursor && scores[$0]==nil && !skipped.contains(key($0,positions[$0]))}
    }
    /// Positions with a graph score or known to have none, and the length of the line.
    static func progress(positions:[String],scores:[Int:Evaluation],skipped:Set<String>)->Progress {
        Progress(done:positions.indices.filter{scores[$0] != nil || skipped.contains(key($0,positions[$0]))}.count,total:positions.count)
    }
    /// Graph points drawn for the line, for the graph's accessibility value.
    static func scored(positions:[String],scores:[Int:Evaluation])->Int {positions.indices.filter{scores[$0] != nil}.count}
}
