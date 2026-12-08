import Foundation

extension KifuStats {
    /// The archive's copied records as analysis entries. Records of CPU matches are never included; a copied
    /// record without its text (or whose text holds no game) is only counted, as `withoutText`.
    static func entries(_ records:[GameRecord])->(entries:[Entry],withoutText:Int) {
        var out=[Entry](),skipped=0
        for r in records where r.source=="import" {
            if let e=entry(id:r.id,source:r.source,original:r.original,result:r.result,moves:r.moves,saved:r.created,positions:r.positions){out.append(e)}else{skipped+=1}
        }
        return (out,skipped)
    }
}

/// The account names and the filter of 成績分析, kept between launches.
enum AnalysisSettings {
    static let accountsKey="analysis_accounts",filterKey="analysis_filter"
    static func accounts(_ defaults:UserDefaults = .standard)->[String] {(defaults.stringArray(forKey:accountsKey) ?? []).filter{!KifuMeta.trim($0).isEmpty}}
    static func filter(_ defaults:UserDefaults = .standard)->String {defaults.string(forKey:filterKey) ?? ""}
    static func save(accounts:[String],filter:String,_ defaults:UserDefaults = .standard){defaults.set(accounts,forKey:accountsKey);defaults.set(filter,forKey:filterKey)}
    static func reset(_ defaults:UserDefaults = .standard){defaults.removeObject(forKey:accountsKey);defaults.removeObject(forKey:filterKey)}
    /// Account names typed by hand: separated by commas (half or full width), 、 or new lines.
    static func split(_ text:String)->[String] {text.components(separatedBy:CharacterSet(charactersIn:",，、\n")).map{KifuMeta.trim($0)}.filter{!$0.isEmpty}}
}
